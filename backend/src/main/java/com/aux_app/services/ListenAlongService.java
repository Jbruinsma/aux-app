package com.aux_app.services;

import com.aux_app.dto.music_piece.MusicPieceOverview;
import com.aux_app.dto.users.FriendListen;
import com.aux_app.dto.users.ListenAlong;
import com.aux_app.dto.users.Listeners;
import com.aux_app.dto.users.PlaylistOwner;
import com.aux_app.entity.FollowId;
import com.aux_app.entity.UserEntity;
import com.aux_app.error.AuxException;
import com.aux_app.repository.FollowRepository;
import com.aux_app.repository.MusicPieceRepository;
import com.aux_app.repository.UserRepository;
import com.aux_app.services.LiveEventService.Section;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

// Listening along: a listener's player follows what another user (the host) plays. Who follows whom is kept in
// memory, like NowPlayingService: a restart ends every session, and the client sees `username: null` on reconnect.
// The listener gets the host's playback in the `listen-along` event, the host sees their listeners in `listeners`.
// It ends when the listener stops or plays something else, the host's privacy or a follow change leaves the listener
// out, or the listener stays offline past one sweep.
@Service
public class ListenAlongService {

    public enum EndedReason { STOPPED, FRIEND_TURNED_OFF, NOT_FRIENDS, OFFLINE, HOST_LISTENING_ALONG }

    // listener -> host (internal ids). LinkedHashMap keeps the listeners event in start order; guarded by `this`
    private final Map<String, String> hosts = new LinkedHashMap<>();
    // Why a listener's session ended, until a `listen-along` event has carried it
    private final Map<String, EndedReason> endedReasons = new ConcurrentHashMap<>();
    // Listeners seen offline by the last sweep; ended if still offline at the next one (15-30 s), so a stream
    // reconnecting with a fresh token doesn't end anything
    private final Set<String> offlineLastSweep = ConcurrentHashMap.newKeySet();

    private final UserRepository users;
    private final FollowRepository follows;
    private final MusicPieceRepository musicPieces;
    private final NowPlayingService nowPlaying;
    private final LiveEventService liveEvents;
    private final FriendsService friends;
    private final ApplicationEventPublisher events;

    public ListenAlongService(UserRepository users, FollowRepository follows, MusicPieceRepository musicPieces,
                              NowPlayingService nowPlaying, LiveEventService liveEvents, FriendsService friends,
                              ApplicationEventPublisher events) {
        this.users = users;
        this.follows = follows;
        this.musicPieces = musicPieces;
        this.nowPlaying = nowPlaying;
        this.liveEvents = liveEvents;
        this.friends = friends;
        this.events = events;
    }

    // ---- Who may see and listen along ----

    // Whether `viewerId` (internal id, null when signed out) may see what `owner` plays. The owner always can
    public boolean canSee(UserEntity owner, @Nullable String viewerId) {
        if (owner.getUserId().equals(viewerId)) return true;
        return owner.getListeningVisibility().includes(follows(viewerId, owner.getUserId()), follows(owner.getUserId(), viewerId));
    }

    // Listening along shows what the owner plays as they play it, so it also needs listeningVisibility
    public boolean canListenAlong(UserEntity owner, @Nullable String viewerId) {
        if (viewerId == null || owner.getUserId().equals(viewerId)) return false;
        boolean viewerFollows = follows(viewerId, owner.getUserId());
        boolean ownerFollows = follows(owner.getUserId(), viewerId);
        return owner.getListeningVisibility().includes(viewerFollows, ownerFollows)
                && owner.getListenAlongAudience().includes(viewerFollows, ownerFollows);
    }

    private boolean follows(@Nullable String followerId, @Nullable String followingId) {
        return followerId != null && followingId != null && this.follows.existsById(new FollowId(followerId, followingId));
    }

    // What `owner` is playing as `viewerId` sees it; null when they're offline, paused, playing a private piece, or
    // hidden from the viewer
    public @Nullable FriendListen nowPlayingFor(UserEntity owner, @Nullable String viewerId) {
        if (!liveEvents.isOnline(owner.getUserId()) || !canSee(owner, viewerId)) return null;
        NowPlayingService.Listening listening = nowPlaying.current(owner.getUserId());
        if (listening == null) return null;
        List<MusicPieceOverview> piece = musicPieces.findOverviews(List.of(listening.publicMusicPieceId()), viewerId);
        return piece.isEmpty() ? null : FriendsService.listen(piece.getFirst(), listening.startedAt());
    }

    // ---- Starting and ending ----

    // Replaces any earlier session of the caller. Synchronized so two users can't start listening along with each
    // other at the same moment: whoever comes second gets the 409
    public synchronized ListenAlong start(UserEntity caller, String username) {
        UserEntity host = users.findByUsernameIgnoreCase(username.strip());
        if (host == null || host.getUserId().equals(caller.getUserId())) {
            throw friendNotFound();
        }
        if (!canListenAlong(host, caller.getUserId())) {
            boolean friends = follows(caller.getUserId(), host.getUserId()) && follows(host.getUserId(), caller.getUserId());
            // A non-friend the host didn't open it to learns nothing more than before listening privacy existed
            if (!friends) throw friendNotFound();
            throw new AuxException(HttpStatus.FORBIDDEN, "LISTEN_ALONG_OFF",
                    "They turned listening along off", "username");
        }
        // No chains: everyone listens along with someone who's playing their own music. Joining someone who is
        // listening along would put the caller one step behind, and a chain back to the caller would never play
        String hostsHost = hosts.get(host.getUserId());
        if (caller.getUserId().equals(hostsHost)) {
            throw new AuxException(HttpStatus.CONFLICT, "LISTENING_ALONG_WITH_YOU",
                    "They're already listening along with you", "username");
        }
        if (hostsHost != null) {
            throw new AuxException(HttpStatus.CONFLICT, "HOST_LISTENING_ALONG",
                    "They're listening along with someone else", "username");
        }
        // The caller's own listeners would end up two steps behind, so their sessions end
        for (String listener : listenersOf(caller.getUserId())) end(listener, EndedReason.HOST_LISTENING_ALONG);

        String previous = hosts.put(caller.getUserId(), host.getUserId());
        endedReasons.remove(caller.getUserId());
        offlineLastSweep.remove(caller.getUserId());
        Set<String> hostsToRefresh = new HashSet<>(Set.of(host.getUserId()));
        if (previous != null) hostsToRefresh.add(previous);
        liveEvents.refresh(hostsToRefresh, Set.of(Section.LISTENERS));
        liveEvents.refresh(Set.of(caller.getUserId()), Set.of(Section.LISTEN_ALONG));
        events.publishEvent(new FriendsService.ListeningChanged(caller.getUserId()));
        return new ListenAlong(host.getUsername(), FriendsService.serverTime(), nowPlayingFor(host, caller.getUserId()), null);
    }

    public void stop(String listenerId) {
        end(listenerId, EndedReason.STOPPED);
    }

    private void end(String listenerId, EndedReason reason) {
        String host;
        synchronized (this) {
            host = hosts.remove(listenerId);
        }
        if (host == null) return;
        endedReasons.put(listenerId, reason);
        offlineLastSweep.remove(listenerId);
        liveEvents.refresh(Set.of(listenerId), Set.of(Section.LISTEN_ALONG));
        liveEvents.refresh(Set.of(host), Set.of(Section.LISTENERS));
        events.publishEvent(new FriendsService.ListeningChanged(listenerId));
    }

    // Who `owner` is listening along with, as `viewerId` may see it
    public @Nullable String listeningAlongWithFor(UserEntity owner, @Nullable String viewerId) {
        return canSee(owner, viewerId) ? hostUsername(owner.getUserId()) : null;
    }

    // The username of whoever `listenerId` (internal id) is listening along with, or null
    public @Nullable String hostUsername(String listenerId) {
        String hostId;
        synchronized (this) {
            hostId = hosts.get(listenerId);
        }
        return hostId == null ? null : users.findById(hostId).map(UserEntity::getUsername).orElse(null);
    }

    // Called before the listener's own now-playing report is stored. Playing something the host isn't (or just
    // was, in case the report crossed the host's switch) means they played something themselves. Pauses never end it
    public void onReport(String listenerId, String publicMusicPieceId, boolean isPlaying) {
        String host;
        synchronized (this) {
            host = hosts.get(listenerId);
        }
        if (host == null || !isPlaying) return;
        Set<String> hostPieces = nowPlaying.recentPieces(host);
        if (!hostPieces.isEmpty() && !hostPieces.contains(publicMusicPieceId)) {
            end(listenerId, EndedReason.STOPPED);
        }
    }

    // After a privacy or follow change: ends the sessions of `hostId`'s listeners who may no longer listen along
    public void recheck(String hostId, EndedReason reason) {
        UserEntity host = users.findById(hostId).orElse(null);
        for (String listener : listenersOf(hostId)) {
            if (host == null || !canListenAlong(host, listener)) end(listener, reason);
        }
    }

    // Ends sessions whose listener stayed offline for a whole sweep, or whose host's account is gone
    @Scheduled(fixedRate = 15_000)
    public void sweep() {
        Map<String, String> sessions;
        synchronized (this) {
            sessions = Map.copyOf(hosts);
        }
        offlineLastSweep.retainAll(sessions.keySet());
        sessions.forEach((listener, host) -> {
            if (liveEvents.isOnline(listener)) {
                offlineLastSweep.remove(listener);
            } else if (!offlineLastSweep.add(listener)) {
                end(listener, EndedReason.OFFLINE);
            }
            if (!liveEvents.isOnline(host) && !users.existsById(host)) {
                end(listener, EndedReason.NOT_FRIENDS);
            }
        });
    }

    // ---- Events ----

    // Friends who are online get the changed Friend; listeners get the host's new playback
    @TransactionalEventListener(fallbackExecution = true)
    public void onListeningChanged(FriendsService.ListeningChanged change) {
        String userId = change.userId();
        Set<String> online = follows.findFriendIds(userId).stream().filter(liveEvents::isOnline)
                .collect(Collectors.toSet());
        liveEvents.sendEach(online, "friends", viewer -> friends.friend(viewer, userId).orElse(null));
        Set<String> listeners = listenersOf(userId);
        if (!listeners.isEmpty()) {
            liveEvents.refresh(listeners, Set.of(Section.LISTEN_ALONG));
        }
    }

    // The `listen-along` section for a listener. An ended session's reason goes out once
    public ListenAlong state(String listenerId) {
        String hostId;
        synchronized (this) {
            hostId = hosts.get(listenerId);
        }
        UserEntity host = hostId == null ? null : users.findById(hostId).orElse(null);
        if (host == null) {
            EndedReason reason = endedReasons.remove(listenerId);
            return new ListenAlong(null, FriendsService.serverTime(), null, reason == null ? null : reason.name());
        }
        return new ListenAlong(host.getUsername(), FriendsService.serverTime(), nowPlayingFor(host, listenerId), null);
    }

    // The `listeners` section for a host
    public Listeners listeners(String hostId) {
        List<String> ids = List.copyOf(listenersOf(hostId));
        return new Listeners(users.findAllById(ids).stream()
                .sorted(Comparator.comparingInt(u -> ids.indexOf(u.getUserId())))
                .map(u -> new PlaylistOwner(u.getPublicId(), u.getProfilePictureUrl(), u.getUsername()))
                .toList());
    }

    private synchronized Set<String> listenersOf(String hostId) {
        return hosts.entrySet().stream().filter(e -> e.getValue().equals(hostId)).map(Map.Entry::getKey)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private static AuxException friendNotFound() {
        return new AuxException(HttpStatus.NOT_FOUND, "FRIEND_NOT_FOUND", "No such friend", "username");
    }
}
