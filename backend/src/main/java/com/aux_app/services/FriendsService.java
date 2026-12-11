package com.aux_app.services;

import com.aux_app.dto.music_piece.MusicPieceOverview;
import com.aux_app.dto.users.Friend;
import com.aux_app.dto.users.FriendActivity;
import com.aux_app.dto.users.FriendActivityResponse;
import com.aux_app.dto.users.FriendListen;
import com.aux_app.dto.users.FriendsResponse;
import com.aux_app.dto.users.ListeningAudience;
import com.aux_app.entity.MusicPieceEntity;
import com.aux_app.entity.UserEntity;
import com.aux_app.repository.FollowRepository;
import com.aux_app.repository.MusicPieceRepository;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

// Friends are users who follow each other. The order mixes the database (latest plays) with live state (who's online,
// what's playing), so every friend is loaded and sorted here, then one page is cut out.
// ponytail: loads all of a user's friends per page; fine until someone has thousands
@Service
public class FriendsService {

    // Online first, then the most recent listen (playing now or last played), friends with none last, then username
    static final Comparator<Friend> ORDER = Comparator
            .comparing(Friend::isOnline, Comparator.reverseOrder())
            .thenComparing(FriendsService::latestListen, Comparator.nullsLast(Comparator.reverseOrder()))
            .thenComparing(Friend::username, String.CASE_INSENSITIVE_ORDER);

    // Published when what friends see of a user changes: their player reported, a play was counted, they came
    // online or went offline, or they changed their listening privacy. ListenAlongService sends the `friends` and
    // `listen-along` events for it
    public record ListeningChanged(String userId) {}

    private final FollowRepository follows;
    private final MusicPieceRepository musicPieces;
    private final LiveEventService liveEvents;
    private final NowPlayingService nowPlaying;
    private final ApplicationEventPublisher events;
    // Lazy: ListenAlongService needs this service too
    private final ObjectProvider<ListenAlongService> listenAlong;

    public FriendsService(FollowRepository follows, MusicPieceRepository musicPieces, LiveEventService liveEvents,
                          NowPlayingService nowPlaying, ApplicationEventPublisher events,
                          ObjectProvider<ListenAlongService> listenAlong) {
        this.follows = follows;
        this.musicPieces = musicPieces;
        this.liveEvents = liveEvents;
        this.nowPlaying = nowPlaying;
        this.events = events;
        this.listenAlong = listenAlong;
    }

    // The server's clock, sent next to `nowPlaying.at` so a client works out the position without trusting its own
    public static Instant serverTime() {
        return Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }

    // Publishes the caller's player state for their friends. An unknown or private piece just clears it, so the
    // caller learns nothing about pieces they can't see and the player never has to handle an error
    public void updateNowPlaying(UserEntity user, String publicMusicPieceId, double positionSeconds, boolean isPlaying) {
        MusicPieceEntity piece = musicPieces.findByPublicId(publicMusicPieceId);
        if (piece == null) {
            nowPlaying.clear(user.getUserId());
        } else {
            nowPlaying.update(user.getUserId(), piece, positionSeconds, isPlaying);
        }
        events.publishEvent(new ListeningChanged(user.getUserId()));
    }

    public FriendsResponse list(UserEntity user, int limit, int offset) {
        List<Friend> friends = friends(user.getUserId(), null);
        int from = Math.min(offset, friends.size());
        return new FriendsResponse(friends.size(), serverTime(),
                friends.subList(from, Math.min(from + limit, friends.size())));
    }

    public FriendActivityResponse activity(UserEntity user, int limit) {
        List<FollowRepository.ActivityRow> rows = follows.findFriendActivity(user.getUserId(), limit);
        Map<String, MusicPieceOverview> pieces = overviews(
                rows.stream().map(FollowRepository.ActivityRow::getMusicPieceId).collect(Collectors.toSet()),
                user.getUserId());
        return new FriendActivityResponse(rows.stream().map(row -> {
            FriendListen listen = listen(pieces.get(row.getMusicPieceId()), Instant.ofEpochMilli(row.getPlayedAt()));
            return listen == null ? null : new FriendActivity(row.getUserId(), row.getUsername(), row.getPfpUrl(), listen);
        }).filter(Objects::nonNull).toList());
    }

    // The pieces (public ids) as the viewer sees them, by id
    private Map<String, MusicPieceOverview> overviews(Set<String> pieceIds, String viewerId) {
        return musicPieces.findOverviews(List.copyOf(pieceIds), viewerId)
                .stream().collect(Collectors.toMap(MusicPieceOverview::musicPieceId, Function.identity()));
    }

    // One friend (internal id) as the viewer sees them; empty when they aren't friends (anymore)
    public Optional<Friend> friend(String viewerId, String friendId) {
        return friends(viewerId, Set.of(friendId)).stream().findFirst();
    }

    // The viewer's friends, sorted; only those in `only` (internal ids) when it's given
    private List<Friend> friends(String viewerId, @Nullable Set<String> only) {
        List<FollowRepository.FriendRow> rows = follows.findFriends(viewerId).stream()
                .filter(row -> only == null || only.contains(row.getInternalUserId())).toList();

        // Who's online and playing, read once per friend so the sort sees one consistent snapshot. Friends are in
        // every audience but NO_ONE
        record Live(FollowRepository.FriendRow row, boolean online, boolean visible, boolean canListenAlong,
                    NowPlayingService.@Nullable Listening listening) {}
        List<Live> live = rows.stream().map(row -> {
            boolean online = liveEvents.isOnline(row.getInternalUserId());
            boolean visible = ListeningAudience.valueOf(row.getListeningVisibility()).includes(true, true);
            boolean canListenAlong = visible
                    && ListeningAudience.valueOf(row.getListenAlongAudience()).includes(true, true);
            return new Live(row, online, visible, canListenAlong,
                    online && visible ? nowPlaying.current(row.getInternalUserId()) : null);
        }).toList();

        Set<String> pieceIds = new HashSet<>();
        for (Live l : live) {
            if (l.visible() && !l.row().getMusicPieceId().isEmpty()) pieceIds.add(l.row().getMusicPieceId());
            if (l.listening() != null) pieceIds.add(l.listening().publicMusicPieceId());
        }
        Map<String, MusicPieceOverview> pieces = overviews(pieceIds, viewerId);

        return live.stream().map(l -> {
            FollowRepository.FriendRow row = l.row();
            FriendListen now = l.listening() == null ? null
                    : listen(pieces.get(l.listening().publicMusicPieceId()), l.listening().startedAt());
            FriendListen last = !l.visible() || row.getMusicPieceId().isEmpty() ? null
                    : listen(pieces.get(row.getMusicPieceId()), Instant.ofEpochMilli(row.getPlayedAt()));
            Instant lastActiveAt = l.visible() ? latest(nowPlaying.lastActiveAt(row.getInternalUserId()),
                    last == null ? null : last.at()) : null;
            ListenAlongService along = listenAlong.getIfAvailable();
            String alongWith = l.visible() && along != null ? along.hostUsername(row.getInternalUserId()) : null;
            return new Friend(row.getUserId(), row.getUsername(), row.getPfpUrl(), l.online(), now, last,
                    l.canListenAlong(), alongWith, lastActiveAt);
        }).sorted(ORDER).toList();
    }

    // Null if the piece was made private between reading the play and loading the piece
    static @Nullable FriendListen listen(@Nullable MusicPieceOverview piece, Instant at) {
        return piece == null || !piece.isPublic() ? null : new FriendListen(piece, at);
    }

    private static @Nullable Instant latest(@Nullable Instant a, @Nullable Instant b) {
        if (a == null) return b;
        return b == null || a.isAfter(b) ? a : b;
    }

    private static @Nullable Instant latestListen(Friend friend) {
        if (friend.nowPlaying() != null) return friend.nowPlaying().at();
        return friend.lastPlayed() == null ? null : friend.lastPlayed().at();
    }
}
