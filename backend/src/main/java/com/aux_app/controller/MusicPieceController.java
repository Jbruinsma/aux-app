package com.aux_app.controller;

import com.aux_app.auth.CurrentUser;
import com.aux_app.auth.OptionalCurrentUser;
import com.aux_app.dto.music_piece.MusicPieceCreationDetails;
import com.aux_app.dto.music_piece.MusicPieceDetails;
import com.aux_app.dto.music_piece.MusicPieceDetailsUpdate;
import com.aux_app.dto.music_piece.DiscoverResponse;
import com.aux_app.dto.base.Message;
import com.aux_app.dto.music_piece.MusicPieceOverview;
import com.aux_app.dto.music_piece.MusicPieceStream;
import com.aux_app.dto.music_piece.PlayEventCreation;
import com.aux_app.dto.music_piece.UploadedMusicPiecesResponse;
import com.aux_app.entity.AlbumEntity;
import com.aux_app.entity.ArtistEntity;
import com.aux_app.entity.MusicPieceEntity;
import com.aux_app.entity.UserEntity;
import com.aux_app.entity.UserFavoriteTrackEntity;
import com.aux_app.entity.UserFavoriteTrackId;
import com.aux_app.error.AuxException;
import com.aux_app.repository.AlbumRepository;
import com.aux_app.repository.ArtistRepository;
import com.aux_app.repository.MusicPieceRepository;
import com.aux_app.repository.PlayEventRepository;
import com.aux_app.repository.UserFavoriteTrackRepository;
import com.aux_app.services.AlbumCatalogService;
import com.aux_app.services.AlbumService;
import com.aux_app.services.LiveEventService;
import com.aux_app.services.PlaybackEventService;
import com.aux_app.services.ProfileListeningService;
import com.aux_app.services.RecommendationService;
import com.aux_app.services.TagService;
import com.aux_app.services.UploadService;
import com.aux_app.services.YoutubeImportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

@RestController
@RequestMapping("/api/music-pieces")
public class MusicPieceController {

    private final UploadService uploads;
    private final ArtistRepository artists;
    private final AlbumRepository albums;
    private final AlbumService albumService;
    private final AlbumCatalogService albumCatalog;
    private final MusicPieceRepository musicPieces;
    private final PlayEventRepository plays;
    private final UserFavoriteTrackRepository favorites;
    private final PlaybackEventService playbackEvents;
    private final TagService tags;
    private final RecommendationService recommendations;
    private final ApplicationEventPublisher events;
    private final YoutubeImportService youtubeImports;

    public MusicPieceController(
            UploadService uploads,
            ArtistRepository artists,
            AlbumRepository albums,
            AlbumService albumService,
            AlbumCatalogService albumCatalog,
            MusicPieceRepository musicPieces,
            PlayEventRepository plays,
            UserFavoriteTrackRepository favorites,
            PlaybackEventService playbackEvents,
            TagService tags,
            RecommendationService recommendations,
            ApplicationEventPublisher events,
            YoutubeImportService youtubeImports
    ) {
        this.uploads = uploads;
        this.artists = artists;
        this.albums = albums;
        this.albumService = albumService;
        this.albumCatalog = albumCatalog;
        this.musicPieces = musicPieces;
        this.plays = plays;
        this.favorites = favorites;
        this.playbackEvents = playbackEvents;
        this.tags = tags;
        this.recommendations = recommendations;
        this.events = events;
        this.youtubeImports = youtubeImports;
    }

    @GetMapping("")
    @Operation(
            summary = "List the caller's uploads",
            description = """
                    Every music piece the caller uploaded, public and private, newest first, each with its artist.
                    `isFavorite` is true when the caller has favorited the piece.
                    Path is `GET /api/music-pieces`, no trailing slash.
                    """)
    @ApiResponse(responseCode = "200", description = "OK; `uploadedMusicPieces` is empty if the caller has uploaded nothing")
    public UploadedMusicPiecesResponse getMusicPieces(
            @CurrentUser UserEntity user
    ) {
        return UploadedMusicPiecesResponse.of(musicPieces.findUploads(user.getUserId()));
    }

    @PostMapping(value = "/create", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Upload a music piece",
            description = """
                    Multipart fields:
                    - `name` (required): at most 200 chars, trimmed.
                    - `artistId` (required): id of an existing artist.
                    - `isPublic`: `true` or `false`, defaults to `false`. A private piece is only playable by its
                      uploader, and by the other collaborators on private playlists the uploader adds it to.
                    - `mp3File`: an MP3, at most 32MB, 30 seconds to 13 minutes long. Counts toward the caller's 2GB
                      storage quota.
                    - `importId`: a READY YouTube import (`POST /api/imports/youtube`), in place of `mp3File`. Send
                      exactly one of the two. Same limits and quota as an upload. Used up once the piece is created;
                      if creating fails (bad field, quota) it stays READY, so fix the form and send it again.
                    - `albumId`: one of the artist's albums (`GET /api/artists/{artistId}/albums`). Omit for a single.
                    - `coverImage`: same rules as a playlist cover. Send the original image; the server crops it to a
                      square and stores it as WebP. Required for a single. With `albumId`, omit it to show the
                      album's cover (`usesAlbumCover` is then true and the piece follows later cover changes), or
                      send it to keep the piece's own cover while it sits in the album.
                    - `tags`: up to 5, one value per tag (repeat the field). Lowercased and trimmed; each is 2-24
                      letters, digits, spaces, `&` or `-`. Unknown tags are created. `GET /api/tags` suggests some.
                    - `trackNumber` (1-99) and `discNumber` (1-20): the piece's place on the album's tracklist.
                      Ignored for a single. Each one not sent comes from the MP3's tags (`TRCK`, `TPOS`); a track
                      number with no disc is on disc 1. When neither has a track number, the album is looked up in
                      Apple's catalog in the background and the piece is matched by title, so `trackNumber` can
                      appear a little later.
                    The caller is the uploader. Returns the new piece; `isFavorite` is always `false`.
                    """)
    @ApiResponse(responseCode = "200", description = "Music piece created; body is the new piece")
    @ApiResponse(responseCode = "400", description = "Missing or bad field, including no cover for a single or not exactly one of `mp3File` and `importId` (code INVALID_FIELD), album of another artist (code ALBUM_ARTIST_MISMATCH), damaged, too short or too long MP3 (codes INVALID_AUDIO, AUDIO_TOO_SHORT, AUDIO_TOO_LONG), or unreadable or too small cover (codes INVALID_IMAGE, IMAGE_TOO_SMALL)")
    @ApiResponse(responseCode = "403", description = "`importId` sent by someone who isn't a tester or admin (code YOUTUBE_IMPORT_FORBIDDEN)")
    @ApiResponse(responseCode = "404", description = "Artist not found (code ARTIST_NOT_FOUND), album not found (code ALBUM_NOT_FOUND), or no such import (code IMPORT_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "Import not READY (code IMPORT_NOT_READY), or already being used by another request (code IMPORT_IN_USE)")
    @ApiResponse(responseCode = "413", description = "Upload would pass the 2GB storage quota (code STORAGE_QUOTA_EXCEEDED), cover over 5MB or 25 megapixels (code IMAGE_TOO_LARGE), or file over 32MB (code REQUEST_FAILED)")
    @ApiResponse(responseCode = "415", description = "File is not an MP3 (code UNSUPPORTED_AUDIO_TYPE), or cover is not a JPEG or PNG (code UNSUPPORTED_IMAGE_TYPE)")
    public MusicPieceOverview createMusicPiece(
            @CurrentUser UserEntity user,
            @Valid @ModelAttribute MusicPieceCreationDetails musicPieceCreationDetails
    ) {
        if ((musicPieceCreationDetails.mp3File() == null) == (musicPieceCreationDetails.importId() == null)) {
            throw new AuxException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FIELD",
                    "Send either an MP3 file or a YouTube import",
                    "mp3File"
            );
        }

        // Before the upload, so bad tags fail fast
        List<String> newTags = TagService.normalize(musicPieceCreationDetails.tags());

        ArtistEntity artist = this.artists.findByPublicId(musicPieceCreationDetails.artistId());

        if (artist == null) {
            throw new AuxException(
                    HttpStatus.NOT_FOUND,
                    "ARTIST_NOT_FOUND",
                    "Artist not found",
                    "artistId"
            );
        }

        AlbumEntity album = musicPieceCreationDetails.albumId() == null ? null
                : this.albumService.albumForPiece(musicPieceCreationDetails.albumId(), artist.getArtistId());
        boolean ownCover = musicPieceCreationDetails.coverImage() != null;

        // Before the upload, so a missing cover fails fast. A piece always has a cover: its own or its album's
        if (album == null && !ownCover) {
            throw new AuxException(
                    HttpStatus.BAD_REQUEST,
                    "INVALID_FIELD",
                    "A cover is required unless the piece is in an album",
                    "coverImage"
            );
        }

        // Builds the row once the MP3 is in R2; mp3_file_url gets the R2 key, signed into a URL at play time
        Function<List<UploadService.StoredTrack>, List<MusicPieceEntity>> toPieces =
                stored -> {
                    UploadService.StoredTrack track = stored.getFirst();
                    MusicPieceEntity piece = new MusicPieceEntity(
                            UUID.randomUUID().toString(),
                            user.getUserId(),
                            artist.getArtistId()
                    );
                    piece.setName(musicPieceCreationDetails.name().strip());
                    piece.setIsPublic(musicPieceCreationDetails.isPublic());
                    piece.setMp3FileUrl(track.key());
                    piece.setDurationSeconds(track.durationSeconds());
                    piece.setSizeBytes(track.sizeBytes());
                    if (album != null) {
                        // Read again inside the write transaction, so a cover changed since the lookup isn't missed
                        AlbumEntity current = this.albums.findById(album.getAlbumId()).orElseThrow(() ->
                                new AuxException(HttpStatus.NOT_FOUND, "ALBUM_NOT_FOUND", "Album not found", "albumId"));
                        piece.setAlbumId(current.getAlbumId());
                        if (!ownCover) {
                            piece.setCoverUrl(current.getCoverUrl());
                            piece.setUsesAlbumCover(true);
                        }
                        Integer disc = musicPieceCreationDetails.discNumber();
                        Integer number = musicPieceCreationDetails.trackNumber();
                        piece.setTrack(disc != null ? disc : track.discNumber(),
                                number != null ? number : track.trackNumber());
                    }
                    return List.of(piece);
                };

        // Last of the checks, so a bad form doesn't hold the import. Released below if anything fails
        YoutubeImportService.Claim imported = musicPieceCreationDetails.importId() == null ? null
                : this.youtubeImports.claim(user, musicPieceCreationDetails.importId());

        MusicPieceEntity newMusicPiece;
        try {
            // Uploads the MP3 and saves the row
            newMusicPiece = (imported == null
                    ? this.uploads.storeTracks(user, List.of(musicPieceCreationDetails.mp3File()), toPieces)
                    : this.uploads.storeImportedTrack(user, imported.mp3(), toPieces)
            ).getFirst();

            // A piece without the album's cover needs its own, so a failed cover undoes the whole piece
            if (ownCover) {
                try {
                    this.uploads.replaceMusicPieceCover(newMusicPiece, musicPieceCreationDetails.coverImage());
                } catch (RuntimeException e) {
                    this.musicPieces.delete(newMusicPiece);
                    this.uploads.deleteTrack(newMusicPiece.getMp3FileUrl());
                    throw e;
                }
            }
        } catch (RuntimeException e) {
            if (imported != null) imported.release();
            throw e;
        }
        // The piece has its own copy in R2 now
        if (imported != null) imported.complete();
        if (newTags != null) {
            this.tags.setPieceTags(newMusicPiece.getMusicPieceId(), newTags);
        }
        if (newMusicPiece.getAlbumId() != null && newMusicPiece.getTrackNumber() == null) {
            this.albumCatalog.fill(newMusicPiece.getAlbumId());
        }

        // Live-refreshes the caller's uploads row (see LiveEventService)
        events.publishEvent(new LiveEventService.Update(Set.of(user.getUserId()), Set.of(LiveEventService.Section.UPLOADS)));

        return this.musicPieces.findOverviews(List.of(newMusicPiece.getPublicId()), user.getUserId()).getFirst();
    }

    @GetMapping("/{musicPieceId}")
    @Operation(
            summary = "Get a music piece",
            description = """
                    Public; a token is optional. The piece's details page: the track-list fields plus
                    `durationSeconds`, `playCount` (every recorded listen, all time, shown to everyone) and `createdAt`.
                    The piece must be playable by the caller on its own: public, or uploaded by the caller. With no
                    token only public pieces are found, and `isFavorite` is false. Play it with `/stream` and no
                    `playlistId`.
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "404", description = "Music piece not found or not playable by the caller (code MUSIC_PIECE_NOT_FOUND)")
    public MusicPieceDetails getMusicPiece(
            @OptionalCurrentUser UserEntity user,
            @Parameter(description = "Public id of the music piece", example = "m_92kd0Z") @PathVariable String musicPieceId
    ) {
        MusicPieceEntity piece = this.musicPieces.findByPublicId(musicPieceId);
        String userId = user == null ? null : user.getUserId();

        if (piece == null || !piece.isPlayableBy(userId)) {
            throw new AuxException(
                    HttpStatus.NOT_FOUND,
                    "MUSIC_PIECE_NOT_FOUND",
                    "Music piece not found",
                    "musicPieceId"
            );
        }

        return MusicPieceDetails.of(
                this.musicPieces.findOverviews(List.of(piece.getPublicId()), userId).getFirst(),
                piece.getDurationSeconds(),
                this.plays.countByMusicPieceId(piece.getMusicPieceId()),
                piece.getCreatedAt()
        );
    }

    @PutMapping(value = "/{musicPieceId}", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Edit a music piece's details",
            description = """
                    Partial update of a piece the caller uploaded. Every multipart field is optional; a missing or
                    blank field leaves that value unchanged.
                    - `name`: at most 200 chars, trimmed.
                    - `artistId`: id of an existing artist. Moving to another artist without a new `albumId` takes
                      the piece out of its album; it keeps the cover it shows.
                    - `albumId`: one of the artist's albums (after any `artistId` change) to move the piece into.
                      A piece using its album's cover switches to the new album's cover.
                    - `removeFromAlbum`: `true` makes the piece a single; it keeps the cover it shows, as its own.
                    - `useAlbumCover`: `true` shows the album's cover and follows it from now on (the piece's own
                      cover is deleted); `false` keeps the current image as the piece's own.
                    - `isPublic`: `true` or `false`. Making a piece private marks it unavailable on public playlists
                      and on playlists where the caller is no longer a collaborator; it stays in those playlists.
                    - `coverImage`: same rules as on upload. Replaces the old cover and becomes the piece's own, so
                      the piece stops using its album's cover.
                    - `tags`: same rules as on upload. Replaces all tags; send a single blank `tags` value to remove
                      them all.
                    - `trackNumber` (1-99) and `discNumber` (1-20): the piece's place on its album's tracklist; one
                      sent alone keeps the other. Ignored for a single. Moving the piece to another album or making
                      it a single clears both unless new ones come with the move; a piece that joins an album without
                      them is matched against Apple's catalog, as on upload.
                    The MP3 can't be replaced; upload a new piece instead. Returns the piece after the update.
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "Bad field, including `albumId` with `removeFromAlbum` or `coverImage` with `useAlbumCover=true` (code INVALID_FIELD), album of another artist (code ALBUM_ARTIST_MISMATCH), `useAlbumCover=true` for a single (code NOT_IN_ALBUM), or unreadable or too small cover (codes INVALID_IMAGE, IMAGE_TOO_SMALL)")
    @ApiResponse(responseCode = "404", description = "Music piece not found or not the caller's (code MUSIC_PIECE_NOT_FOUND), artist not found (code ARTIST_NOT_FOUND), or album not found (code ALBUM_NOT_FOUND)")
    @ApiResponse(responseCode = "413", description = "Cover over 5MB or 25 megapixels (code IMAGE_TOO_LARGE), or file over 32MB (code REQUEST_FAILED)")
    @ApiResponse(responseCode = "415", description = "Cover is not a JPEG or PNG (code UNSUPPORTED_IMAGE_TYPE)")
    public MusicPieceOverview editMusicPiece(
            @CurrentUser UserEntity user,
            @Parameter(description = "Public id of the music piece", example = "m_92kd0Z") @PathVariable String musicPieceId,
            @Valid @ModelAttribute MusicPieceDetailsUpdate details
    ) {
        MusicPieceEntity piece = this.musicPieces.findByPublicId(musicPieceId);

        // Someone else's piece looks missing, same as on /stream
        if (piece == null || !piece.getUploaderUserId().equals(user.getUserId())) {
            throw new AuxException(
                    HttpStatus.NOT_FOUND,
                    "MUSIC_PIECE_NOT_FOUND",
                    "Music piece not found",
                    "musicPieceId"
            );
        }

        // Before any write, so bad tags leave the piece unchanged
        List<String> newTags = TagService.normalize(details.tags());

        if (details.artistId() != null) {
            ArtistEntity artist = this.artists.findByPublicId(details.artistId());
            if (artist == null) {
                throw new AuxException(
                        HttpStatus.NOT_FOUND,
                        "ARTIST_NOT_FOUND",
                        "Artist not found",
                        "artistId"
                );
            }
            piece.setArtistId(artist.getArtistId());
        }
        if (details.name() != null) {
            piece.setName(details.name());
        }
        if (details.isPublic() != null) {
            piece.setIsPublic(details.isPublic());
        }
        // After the artist change: the album must belong to the piece's new artist
        String oldAlbumId = piece.getAlbumId();
        String droppedCover = this.albumService.placePiece(
                piece, details.albumId(), details.removeFromAlbum(), details.useAlbumCover(), details.coverImage() != null);
        if (!Objects.equals(oldAlbumId, piece.getAlbumId())) {
            piece.setTrack(null, null);
        }
        if (piece.getAlbumId() != null && (details.discNumber() != null || details.trackNumber() != null)) {
            piece.setTrack(details.discNumber() != null ? details.discNumber() : piece.getDiscNumber(),
                    details.trackNumber() != null ? details.trackNumber() : piece.getTrackNumber());
        }

        if (details.coverImage() != null) {
            this.uploads.replaceMusicPieceCover(piece, details.coverImage());
        } else {
            this.musicPieces.save(piece);
            this.uploads.deleteImageIfUnused(droppedCover);
        }
        if (newTags != null) {
            this.tags.setPieceTags(piece.getMusicPieceId(), newTags);
        }
        if (piece.getAlbumId() != null && piece.getTrackNumber() == null) {
            this.albumCatalog.fill(piece.getAlbumId());
        }

        // ponytail: only the uploader's rows refresh live; other listeners' recents catch up on their next refresh
        events.publishEvent(new LiveEventService.Update(
                Set.of(user.getUserId()),
                Set.of(LiveEventService.Section.UPLOADS, LiveEventService.Section.RECENTS, LiveEventService.Section.TOP_ARTISTS)
        ));

        return this.musicPieces.findOverviews(List.of(piece.getPublicId()), user.getUserId()).getFirst();
    }

    @GetMapping("/{musicPieceId}/discover")
    @Operation(
            summary = "Discover music like a piece",
            description = """
                    Up to 100 public pieces like the given one, best match first. Pieces score for sharing its tags,
                    for sharing the artist's most used tags, and for being played by the same listeners. At most 3
                    are by the same artist. When too few match, the most played pieces of the last 30 days fill in.
                    Leaves out the piece itself, the caller's own uploads and favorites, and pieces the caller played
                    in the last 7 days. Equal matches come back in random order, so results vary between calls.
                    The piece must be playable by the caller on its own: public, or uploaded by the caller.
                    `seed` is that piece, so a page opened straight from a link can show it.
                    """)
    @ApiResponse(responseCode = "200", description = "OK; `musicPieces` is empty if nothing fits")
    @ApiResponse(responseCode = "404", description = "Music piece not found or not playable by the caller (code MUSIC_PIECE_NOT_FOUND)")
    public DiscoverResponse discover(
            @CurrentUser UserEntity user,
            @Parameter(description = "Public id of the music piece", example = "m_92kd0Z") @PathVariable String musicPieceId
    ) {
        MusicPieceEntity piece = this.musicPieces.findByPublicId(musicPieceId);

        if (piece == null || !piece.isPlayableBy(user.getUserId())) {
            throw new AuxException(
                    HttpStatus.NOT_FOUND,
                    "MUSIC_PIECE_NOT_FOUND",
                    "Music piece not found",
                    "musicPieceId"
            );
        }

        return new DiscoverResponse(
                this.musicPieces.findOverviews(List.of(piece.getPublicId()), user.getUserId()).getFirst(),
                this.recommendations.discover(piece, user)
        );
    }

    @PutMapping("/{musicPieceId}/favorite")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            summary = "Favorite a music piece",
            description = """
                    Does nothing if the caller already favorited the piece. The piece must be playable by the caller
                    on its own: public, or uploaded by the caller. Favorites of other people's public pieces count
                    toward compatibility, so everyone online gets fresh `matches`.
                    """)
    @ApiResponse(responseCode = "204", description = "Music piece is now a favorite")
    @ApiResponse(responseCode = "404", description = "Music piece not found or not playable by the caller (code MUSIC_PIECE_NOT_FOUND)")
    public void favoriteMusicPiece(
            @CurrentUser UserEntity user,
            @Parameter(description = "Public id of the music piece", example = "m_92kd0Z") @PathVariable String musicPieceId
    ) {
        MusicPieceEntity piece = this.musicPieces.findByPublicId(musicPieceId);

        if (piece == null || !piece.isPlayableBy(user.getUserId())) {
            throw new AuxException(
                    HttpStatus.NOT_FOUND,
                    "MUSIC_PIECE_NOT_FOUND",
                    "Music piece not found",
                    "musicPieceId"
            );
        }

        UserFavoriteTrackId id = new UserFavoriteTrackId(user.getUserId(), piece.getMusicPieceId());

        // Skip the save so a repeat call keeps the original created_at
        if (!this.favorites.existsById(id)) {
            this.favorites.save(new UserFavoriteTrackEntity(user.getUserId(), piece.getMusicPieceId()));
            publishMatches(user);
        }
    }

    @DeleteMapping("/{musicPieceId}/favorite")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(
            summary = "Unfavorite a music piece",
            description = "Does nothing if the piece wasn't a favorite or doesn't exist. Works on a piece that has since gone private, so a favorite can always be taken back."
    )
    @ApiResponse(responseCode = "204", description = "Music piece is no longer a favorite")
    public void unfavoriteMusicPiece(
            @CurrentUser UserEntity user,
            @Parameter(description = "Public id of the music piece", example = "m_92kd0Z") @PathVariable String musicPieceId
    ) {
        MusicPieceEntity piece = this.musicPieces.findByPublicId(musicPieceId);
        UserFavoriteTrackId id = piece == null ? null : new UserFavoriteTrackId(user.getUserId(), piece.getMusicPieceId());

        if (id != null && this.favorites.existsById(id)) {
            this.favorites.deleteById(id);
            publishMatches(user);
        }
    }

    private void publishMatches(UserEntity user) {
        events.publishEvent(new ProfileListeningService.Changed(user.getUserId()));
        events.publishEvent(LiveEventService.Update.everyoneOnline(Set.of(LiveEventService.Section.MATCHES)));
    }

    @GetMapping("/{musicPieceId}/stream")
    @Operation(
            summary = "Get a playable URL for a music piece",
            description = """
                    Returns a signed URL to the MP3 in the private audio bucket, valid for `expiresInSeconds`.
                    Fetch a new one when it runs out. A private piece is only playable by its uploader, or from a
                    private playlist whose owner or accepted member uploaded it (pass that `playlistId`).
                    Also returns a single-use `playToken` for reporting the listen to `/plays`, and
                    `minListenSeconds`, how much must play before the listen counts. Pass `playlistId`
                    when playing from a playlist; the playlist must contain the piece and be visible to the caller.
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "404", description = "Music piece not found, or not playable by the caller (code MUSIC_PIECE_NOT_FOUND), or playlist not found, not visible, or without this piece (code PLAYLIST_NOT_FOUND)")
    public MusicPieceStream getMusicPieceStream(
            @CurrentUser UserEntity user,
            @PathVariable String musicPieceId,
            @Parameter(description = "Public id of the playlist the piece is played from") @RequestParam(required = false) String playlistId
    ) {
        MusicPieceEntity piece = this.musicPieces.findByPublicId(musicPieceId);

        if (piece == null) {
            throw new AuxException(
                    HttpStatus.NOT_FOUND,
                    "MUSIC_PIECE_NOT_FOUND",
                    "Music piece not found",
                    "musicPieceId"
            );
        }

        // Checks the caller can play the piece before any URL is signed
        String playToken = this.playbackEvents.issuePlayToken(user, piece, playlistId);

        return new MusicPieceStream(
                this.uploads.signedAudioUrl(piece),
                (int) UploadService.SIGNED_URL_TTL.toSeconds(),
                playToken,
                PlaybackEventService.minListenSeconds(piece.getDurationSeconds())
        );
    }

    @PostMapping("/{musicPieceId}/plays")
    @Operation(
            summary = "Record a listen of a music piece",
            description = """
                    JSON body: `playToken` from the `/stream` call that started the listen, and
                    `listenDurationSeconds`. Send it once the caller has listened for the `minListenSeconds` from
                    `/stream`: half the piece, at most 4 minutes. Each token counts once.
                    The server credits at most the time since the token was issued and the piece's length, and
                    rejects a listen that overlaps the caller's previous play. It is fine to fetch the next piece's
                    token early, while the current one is still playing.
                    Feeds listening history, last playback and top music pieces.
                    """)
    @ApiResponse(responseCode = "200", description = "Play recorded")
    @ApiResponse(responseCode = "400", description = "Bad field (codes INVALID_FIELD, MALFORMED_BODY), bad, expired or someone else's token (code INVALID_PLAY_TOKEN), or listen too short (code PLAY_TOO_SHORT)")
    @ApiResponse(responseCode = "404", description = "Music piece or playlist no longer available (codes MUSIC_PIECE_NOT_FOUND, PLAYLIST_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "Token already used (code PLAY_ALREADY_RECORDED), or listen overlaps the previous play (code PLAY_OVERLAPS)")
    public Message recordPlay(
            @CurrentUser UserEntity user,
            @PathVariable String musicPieceId,
            @Valid @RequestBody PlayEventCreation playEvent
    ) {
        this.playbackEvents.recordPlay(user, musicPieceId, playEvent.playToken(), playEvent.listenDurationSeconds());
        return new Message("Play recorded");
    }

}
