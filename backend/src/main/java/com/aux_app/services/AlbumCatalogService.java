package com.aux_app.services;

import com.aux_app.entity.AlbumEntity;
import com.aux_app.entity.ArtistEntity;
import com.aux_app.entity.MusicPieceEntity;
import com.aux_app.repository.AlbumRepository;
import com.aux_app.repository.ArtistRepository;
import com.aux_app.repository.MusicPieceRepository;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

// Track numbers for album pieces whose MP3 didn't carry them, from Apple's public catalog (the iTunes Search API: no
// key). Each album is looked up once, in the background, and its tracklist is stored in album_catalog_tracks; pieces
// added later are matched against the stored copy without asking Apple again. A failed lookup (Apple unreachable or
// rate limiting) leaves catalog_status null, so it's tried again when the next piece is added or at the next start.
// The title and album matching rules are the frontend's src/utils/albumOrder.js, ported as they are.
@Service
public class AlbumCatalogService {

    private static final Logger log = LoggerFactory.getLogger(AlbumCatalogService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final String SEARCH_URL = "https://itunes.apple.com/search?";
    private static final String LOOKUP_URL = "https://itunes.apple.com/lookup?";
    // Apple allows about 20 calls a minute per IP; after a failure, wait longer before the next album
    private static final long CALL_GAP_MILLIS = 3_500;
    private static final long FAILURE_PAUSE_MILLIS = 60_000;

    private final AlbumRepository albums;
    private final ArtistRepository artists;
    private final MusicPieceRepository musicPieces;
    private final TransactionTemplate transactions;
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10)).followRedirects(HttpClient.Redirect.NORMAL).build();
    // ponytail: one daemon thread and an in-memory queue; albums still queued at shutdown are found again at start
    private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "album-catalog");
        t.setDaemon(true);
        return t;
    });
    private final Set<String> queued = ConcurrentHashMap.newKeySet();
    private long nextCallAt; // worker thread only

    public AlbumCatalogService(
            AlbumRepository albums,
            ArtistRepository artists,
            MusicPieceRepository musicPieces,
            TransactionTemplate transactions
    ) {
        this.albums = albums;
        this.artists = artists;
        this.musicPieces = musicPieces;
        this.transactions = transactions;
    }

    // Call after a piece without a track number was saved into the album (internal id): numbers it from the stored
    // tracklist, or queues the album's lookup if it hasn't been looked up yet
    public void fill(String albumId) {
        AlbumEntity album = albums.findById(albumId).orElse(null);
        if (album == null) return;
        if ("FOUND".equals(album.getCatalogStatus())) {
            assignNumbers(albumId);
        } else if (album.getCatalogStatus() == null && queued.add(albumId)) {
            worker.submit(() -> lookUp(albumId));
        }
    }

    // After a rename the old lookup may have found the wrong album, or none (a misspelled or masked name)
    public void forget(String albumId) {
        transactions.executeWithoutResult(status -> albums.findById(albumId).ifPresent(album -> {
            albums.clearCatalogTracks(albumId);
            album.setCatalogStatus(null);
            albums.save(album);
        }));
        queued.remove(albumId);
        fill(albumId);
    }

    // Albums that were waiting when the app last stopped, and albums from before track numbers existed
    @EventListener(ApplicationReadyEvent.class)
    public void backfill() {
        albums.findAlbumsAwaitingCatalog().forEach(this::fill);
    }

    private void lookUp(String albumId) {
        try {
            AlbumEntity album = albums.findById(albumId).orElse(null);
            if (album == null || album.getCatalogStatus() != null) return;
            String artist = artists.findById(album.getArtistId()).map(ArtistEntity::getArtistName).orElse("");
            List<Track> tracks = fetchTracklist(artist, album.getAlbumName());
            transactions.executeWithoutResult(status -> {
                AlbumEntity current = albums.findById(albumId).orElse(null);
                // Renamed while Apple was asked: forget() queued the new name
                if (current == null || !current.getAlbumName().equals(album.getAlbumName())) return;
                tracks.forEach(t -> albums.addCatalogTrack(albumId, t.disc(), t.track(), t.title()));
                current.setCatalogStatus(tracks.isEmpty() ? "MISSING" : "FOUND");
                albums.save(current);
            });
            assignNumbers(albumId);
        } catch (IOException | RuntimeException e) {
            log.warn("Catalog lookup for album {} failed: {}", albumId, e.toString());
            nextCallAt = System.currentTimeMillis() + FAILURE_PAUSE_MILLIS;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            queued.remove(albumId);
        }
    }

    // Matches the album's unnumbered pieces, oldest first, to tracks no other piece holds
    private void assignNumbers(String albumId) {
        transactions.executeWithoutResult(status -> {
            List<Track> catalog = albums.findCatalogTracks(albumId).stream()
                    .map(r -> new Track(r.getDiscNumber(), r.getTrackNumber(), r.getTitle())).toList();
            if (catalog.isEmpty()) return;
            List<MusicPieceEntity> pieces = musicPieces.findByAlbumIdOrderByCreatedAt(albumId);
            Set<List<Integer>> taken = new HashSet<>();
            List<MusicPieceEntity> unnumbered = new ArrayList<>();
            for (MusicPieceEntity piece : pieces) {
                if (piece.getTrackNumber() == null) unnumbered.add(piece);
                else taken.add(List.of(piece.getDiscNumber(), piece.getTrackNumber()));
            }
            List<Track> free = catalog.stream().filter(t -> !taken.contains(List.of(t.disc(), t.track()))).toList();
            matchTracks(unnumbered.stream().map(MusicPieceEntity::getName).toList(), free).forEach((i, track) -> {
                unnumbered.get(i).setTrack(track.disc(), track.track());
                musicPieces.save(unnumbered.get(i));
            });
        });
    }

    // ---- Apple's catalog ----

    record Track(int disc, int track, String title) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Results(List<Item> results) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Item(String wrapperType, String kind, Long artistId, String artistName, Long collectionId,
                String collectionName, String collectionExplicitness, Integer trackCount, Integer discNumber,
                Integer trackNumber, String trackName) {}

    // The album's tracklist in order, empty when Apple doesn't have it. Throws when Apple can't be reached
    private List<Track> fetchTracklist(String artist, String album) throws IOException, InterruptedException {
        Item found = findAlbum(artist, album);
        if (found == null) return List.of();
        return get(LOOKUP_URL + query("id", found.collectionId(), "entity", "song")).stream()
                .filter(i -> "track".equals(i.wrapperType()) && "song".equals(i.kind()) && i.trackNumber() != null)
                .map(i -> new Track(i.discNumber() == null ? 1 : i.discNumber(), i.trackNumber(),
                        Objects.requireNonNullElse(i.trackName(), "")))
                .filter(t -> t.disc() >= 1 && t.disc() <= 20 && t.track() >= 1 && t.track() <= 99)
                .sorted(Comparator.comparingInt(Track::disc).thenComparingInt(Track::track))
                .toList();
    }

    // The artist's own album list finds albums a plain search ranks below singles and remixes ("Blonde",
    // "Currents"); the plain search is the fallback for an artist Apple names differently
    private Item findAlbum(String artist, String album) throws IOException, InterruptedException {
        String artistKey = squash(plain(artist));
        Long artistId = get(SEARCH_URL + query("term", artist, "entity", "musicArtist", "media", "music", "limit", 5))
                .stream().filter(r -> artistKey.equals(squash(plain(r.artistName()))))
                .map(Item::artistId).filter(Objects::nonNull).findFirst().orElse(null);
        if (artistId != null) {
            Item found = pickAlbum(get(LOOKUP_URL + query("id", artistId, "entity", "album", "limit", 200)).stream()
                    .filter(i -> "collection".equals(i.wrapperType())).toList(), artist, album);
            if (found != null) return found;
        }
        return pickAlbum(get(SEARCH_URL + query("term", artist + " " + album, "entity", "album", "media", "music",
                "limit", 25)), artist, album);
    }

    private List<Item> get(String url) throws IOException, InterruptedException {
        long wait = nextCallAt - System.currentTimeMillis();
        if (wait > 0) Thread.sleep(wait);
        nextCallAt = System.currentTimeMillis() + CALL_GAP_MILLIS;
        HttpResponse<String> response = http.send(
                HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IOException("Apple answered " + response.statusCode());
        }
        List<Item> results = JSON.readValue(response.body(), Results.class).results();
        return results == null ? List.of() : results;
    }

    private static String query(Object... pairs) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < pairs.length; i += 2) {
            if (i > 0) out.append('&');
            out.append(pairs[i]).append('=').append(URLEncoder.encode(String.valueOf(pairs[i + 1]), StandardCharsets.UTF_8));
        }
        return out.toString();
    }

    // ---- Matching, as in the frontend's albumOrder.js ----

    private static final Pattern EDITION = Pattern.compile(
            "\\b(deluxe|expanded|extended|special|anniversary|remaster(ed)?|bonus|complete|collector'?s|platinum|super)\\b");
    private static final Pattern FEATURE_IN_BRACKETS = Pattern.compile("[(\\[]\\s*(feat|ft|featuring|with)\\.?\\s[^)\\]]*[)\\]]");
    private static final Pattern FEATURE_AT_END = Pattern.compile("\\s[-–]?\\s*(feat|ft|featuring)\\.?\\s.*$");
    // Notes on which release a track is from, not which song it is: "[Bonus Track]", "(Extended Version)", "(2011
    // Remaster)". "Remix", "Live", "Radio Edit" and "Acoustic" stay, since those are different recordings
    private static final Pattern RELEASE_NOTE = Pattern.compile("[(\\[]\\s*(bonus( track)?|(extended|album|explicit|clean"
            + "|original|lp|deluxe|single)( version| edition)?|(\\d{4} )?remaster(ed)?( \\d{4})?( version)?)\\s*[)\\]]");
    private static final Pattern IN_BRACKETS = Pattern.compile("[(\\[][^)\\]]*[)\\]]");
    private static final Pattern DASH_SUFFIX = Pattern.compile("\\s[-–]\\s.*$");

    // Lowercase, no accents, straight apostrophes, "&" as "and"
    static String plain(String text) {
        return Normalizer.normalize(Objects.requireNonNullElse(text, ""), Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[’‘`´]", "'")
                .replace("&", " and ");
    }

    private static String withoutFeatures(String text) {
        return FEATURE_AT_END.matcher(FEATURE_IN_BRACKETS.matcher(text).replaceAll(" ")).replaceAll(" ");
    }

    private static String withoutExtras(String text) {
        return DASH_SUFFIX.matcher(IN_BRACKETS.matcher(text).replaceAll(" ")).replaceAll(" ");
    }

    private static String squash(String text) {
        return text.replaceAll("[^\\p{L}\\p{N}]", "");
    }

    // "Money Trees (feat. Jay Rock)" is "moneytrees", "Swimming Pools (Drank) [Extended Version]" is
    // "swimmingpoolsdrank", "Bitch, Don't Kill My Vibe (feat. JAY-Z) [Remix]" is "bitchdontkillmyviberemix"
    static String titleKey(String title) {
        return squash(RELEASE_NOTE.matcher(withoutFeatures(plain(title))).replaceAll(" "));
    }

    // "Swimming Pools (Drank) [Extended Version]" is "swimmingpools"
    static String baseTitleKey(String title) {
        String key = squash(withoutExtras(withoutFeatures(plain(title))));
        return key.isEmpty() ? titleKey(title) : key;
    }

    // Pairs titles with tracks: exact titles first, so "Bitch, Don't Kill My Vibe" takes the original and not the
    // remix, then bare titles. The earliest free track wins, so a deluxe edition's bonus copy of a song comes last.
    // Each track is used once. Returns title index → track
    static Map<Integer, Track> matchTracks(List<String> titles, List<Track> tracks) {
        Map<Integer, Track> matches = new HashMap<>();
        List<Track> free = new ArrayList<>(tracks);
        for (UnaryOperator<String> key : List.<UnaryOperator<String>>of(AlbumCatalogService::titleKey,
                AlbumCatalogService::baseTitleKey)) {
            for (int i = 0; i < titles.size(); i++) {
                if (matches.containsKey(i)) continue;
                String wanted = key.apply(titles.get(i));
                if (wanted.isEmpty()) continue;
                for (int at = 0; at < free.size(); at++) {
                    if (key.apply(free.get(at).title()).equals(wanted)) {
                        matches.put(i, free.remove(at));
                        break;
                    }
                }
            }
        }
        return matches;
    }

    private static String albumName(String name) {
        return squash(withoutExtras(EDITION.matcher(plain(name)).replaceAll(" ")));
    }

    // The catalog album that is this one: same artist, then the same name exactly, or the same name with the same
    // kind of edition (asking for "Deluxe" picks Apple's deluxe; asking for neither picks the standard one). Clean
    // versions lose to the originals, then more tracks wins. Null when none fits
    static Item pickAlbum(List<Item> results, String artist, String album) {
        String artistKey = squash(plain(artist));
        String exact = squash(plain(album));
        String base = albumName(album);
        boolean edition = EDITION.matcher(plain(album)).find();
        Item best = null;
        int[] bestRank = null;
        for (Item candidate : results) {
            String candidateArtist = squash(plain(candidate.artistName()));
            if (artistKey.isEmpty() || candidateArtist.isEmpty()
                    || !(candidateArtist.contains(artistKey) || artistKey.contains(candidateArtist))) continue;
            int score = 0;
            if (squash(plain(candidate.collectionName())).equals(exact)) score = 3;
            else if (albumName(candidate.collectionName()).equals(base)) {
                score = EDITION.matcher(plain(candidate.collectionName())).find() == edition ? 2 : 1;
            }
            if (score == 0) continue;
            int[] rank = {score, "cleaned".equals(candidate.collectionExplicitness()) ? 0 : 1,
                    Objects.requireNonNullElse(candidate.trackCount(), 0)};
            if (best == null || Arrays.compare(rank, bestRank) > 0) {
                best = candidate;
                bestRank = rank;
            }
        }
        return best;
    }
}
