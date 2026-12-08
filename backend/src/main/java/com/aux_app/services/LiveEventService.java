package com.aux_app.services;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import com.aux_app.dto.music_piece.UploadedMusicPiecesResponse;
import com.aux_app.dto.users.RecentListeningResponse;
import com.aux_app.dto.users.TopArtistsResponse;
import com.aux_app.repository.MusicPieceRepository;
import com.aux_app.repository.UserRepository;

// Keeps every open GET /api/users/me/events stream and pushes fresh sections down them when data changes.
// In memory, so it only works with one backend instance (fine while the DB is SQLite).
//
// Flow:
//   1. connect() registers an emitter and sends a snapshot of every Section
//   2. A service changes data, then publishes new LiveEventService.Update(userIds, sections)
//      through Spring's ApplicationEventPublisher. Services never call this class directly
//   3. onUpdate() runs after that transaction commits and queues the sections for each online user. A worker
//      re-reads each section and sends it to that user's emitters
//
// A section is always sent whole, never as a diff, so the client just replaces what it has.
//
// Where updates are published (who gets notified -> which sections):
//   PlaybackEventService.recordPlay                 caller                      -> RECENTS, TOP_ARTISTS
//                                                   everyone online             -> MATCHES, batched (the player's taste changed)
//   ArtistController.(un)favoriteArtist             everyone online             -> MATCHES, batched
//   MusicPieceController.(un)favoriteMusicPiece     everyone online             -> MATCHES, batched
//   UserController.follow/unfollow                  caller                      -> MATCHES (followed users drop out)
//   MusicPieceController.createMusicPiece           caller                      -> UPLOADS
//   PlaylistService.createPlaylist                  owner                       -> LIBRARY
//   PlaylistService.editPlaylist                    everyone on the playlist    -> LIBRARY, INVITES, NOTIFICATIONS (name, cover)
//   PlaylistService.deletePlaylist                  everyone on the playlist    -> LIBRARY, INVITES, NOTIFICATIONS
//   PlaylistService.addMusicPiecesToPlaylist        everyone on the playlist    -> LIBRARY (totalPieces)
//                                                   owner + members but adder   -> NOTIFICATIONS (TRACKS_ADDED)
//   PlaylistService.removeMusicPieceFromPlaylist    everyone on the playlist    -> LIBRARY (totalPieces)
//   PlaylistService.save/unsavePlaylist             caller                      -> LIBRARY
//   PlaylistMembersService.invite                   invitee                     -> INVITES, NOTIFICATIONS (PLAYLIST_INVITE)
//   PlaylistMembersService.acceptInvite             caller                      -> INVITES, LIBRARY, NOTIFICATIONS
//                                                   owner                       -> NOTIFICATIONS (INVITE_ACCEPTED)
//   PlaylistMembersService.declineInvite            caller                      -> INVITES, NOTIFICATIONS
//   PlaylistMembersService.leave                    caller                      -> LIBRARY, NOTIFICATIONS
//   PlaylistMembersService.updatePermission         that member                 -> INVITES, NOTIFICATIONS (a pending invite shows it)
//   PlaylistMembersService.remove                   removed user                -> INVITES, LIBRARY, NOTIFICATIONS
//   NotificationService.markRead/markAllRead        caller                      -> NOTIFICATIONS (other tabs' badges)
//   AccountService.deleteAccount                    everyone online             -> every section
//   ListenAlongService (start, stop, end, the followed user's player)  listener -> LISTEN_ALONG; followed user -> LISTENERS
// The `friends` event isn't a section: it carries one changed friend, so ListenAlongService sends it with sendEach.
// Coming online (first stream) and going offline (last stream closed) publish FriendsService.ListeningChanged.
// "Everyone on the playlist" is PlaylistRepository.findAudience: owner, members (pending too) and savers.
// Queue: pending holds, per online user, the set of sections waiting to go out, so ten updates to one user's
// library before the worker gets to it are sent once. It can never hold more than online users x sections, however
// many updates arrive, and at most one task per user waits on the executor.
// "Batched": an everyone-online MATCHES update isn't sent right away. It marks matches stale, and pushMatches sends
// them at most once every MATCHES_PUSH_MILLIS. MATCHES for named users (follow/unfollow) still goes out right away.
//
// Not covered yet: username or profile picture changes (they show in other users' library and invites).
@Service
public class LiveEventService {

    private static final Logger log = LoggerFactory.getLogger(LiveEventService.class);

    // Event names the frontend listens for
    public enum Section {
        INVITES("invites"),
        RECENTS("recents"),
        TOP_ARTISTS("top-artists"),
        LIBRARY("library"),
        UPLOADS("uploads"),
        NOTIFICATIONS("notifications"),
        MATCHES("matches"),
        LISTEN_ALONG("listen-along"),
        LISTENERS("listeners");

        public final String eventName;

        Section(String eventName) {
            this.eventName = eventName;
        }
    }

    // What services publish. userIds are internal user ids (UserEntity.getUserId()), not public ones; null means
    // everyone with an open stream (use everyoneOnline)
    public record Update(Set<String> userIds, Set<Section> sections) {
        public static Update everyoneOnline(Set<Section> sections) {
            return new Update(null, sections);
        }
    }

    // userId -> that user's open streams, one per tab
    private final Map<String, Set<SseEmitter>> emitters = new ConcurrentHashMap<>();

    // Every play shifts everyone's matches, and matches are the costliest section: pushing them on each play would
    // recompute them for every online user every few seconds. So plays only mark them stale; see pushMatches
    static final long MATCHES_PUSH_MILLIS = 60_000;
    private final AtomicBoolean matchesStale = new AtomicBoolean();

    // userId -> sections waiting to be sent. Sets are only changed inside the map's atomic merge/remove
    private final Map<String, Set<Section>> pending = new ConcurrentHashMap<>();
    // Users with a send task queued or running, so each has at most one
    private final Set<String> scheduled = ConcurrentHashMap.newKeySet();
    private final TaskExecutor executor;

    private final PlaylistMembersService playlistMembers;
    private final PlaybackEventService playbackEvents;
    private final UserRepository users;
    private final MusicPieceRepository musicPieces;
    private final NotificationService notifications;
    private final CompatibilityService compatibility;
    private final NowPlayingService nowPlaying;
    // Lazy: ListenAlongService needs this service too
    private final ObjectProvider<ListenAlongService> listenAlong;
    private final ApplicationEventPublisher events;

    public LiveEventService(
            PlaylistMembersService playlistMembers,
            PlaybackEventService playbackEvents,
            UserRepository users,
            MusicPieceRepository musicPieces,
            NotificationService notifications,
            CompatibilityService compatibility,
            NowPlayingService nowPlaying,
            ObjectProvider<ListenAlongService> listenAlong,
            ApplicationEventPublisher events,
            @Qualifier("applicationTaskExecutor") TaskExecutor executor
    ) {
        this.listenAlong = listenAlong;
        this.events = events;
        this.playlistMembers = playlistMembers;
        this.playbackEvents = playbackEvents;
        this.users = users;
        this.musicPieces = musicPieces;
        this.notifications = notifications;
        this.compatibility = compatibility;
        this.nowPlaying = nowPlaying;
        this.executor = executor;
    }

    // Called by GET /api/users/me/events. The stream ends when the token does: tokens last 1 hour and can't be
    // revoked, so an open stream must not outlive one. The client then reconnects with a current token.
    public SseEmitter connect(String userId, Instant tokenExpiresAt) {
        long millisLeft = Duration.between(Instant.now(), tokenExpiresAt).toMillis();
        SseEmitter emitter = new SseEmitter(Math.max(millisLeft, 1));

        // compute() is atomic per key, so a tab closing at the same moment can't drop this one
        AtomicBoolean cameOnline = new AtomicBoolean();
        emitters.compute(userId, (id, open) -> {
            cameOnline.set(open == null);
            Set<SseEmitter> set = open == null ? ConcurrentHashMap.newKeySet() : open;
            set.add(emitter);
            return set;
        });
        if (cameOnline.get()) {
            events.publishEvent(new FriendsService.ListeningChanged(userId));
        }

        // Whichever way the stream ends (client left, token expired, write failed), forget it
        emitter.onCompletion(() -> remove(userId, emitter));
        // complete() ends the stream normally. Without it Spring raises AsyncRequestTimeoutException, and
        // AuxErrorHandler can't write its JSON error into an event stream
        emitter.onTimeout(emitter::complete);
        emitter.onError(e -> remove(userId, emitter));

        // Snapshot. Sends before the handler returns are buffered by Spring and flushed once the stream opens
        for (Section section : Section.values()) {
            send(userId, emitter, event(section, load(userId, section)));
        }

        return emitter;
    }

    // Whether the user has the app open: at least one live event stream
    public boolean isOnline(String userId) {
        return emitters.containsKey(userId);
    }

    // Ends every open stream of a user, e.g. after their account is deleted
    public void disconnect(String userId) {
        Set<SseEmitter> open = emitters.remove(userId);
        nowPlaying.clear(userId);
        if (open == null) return;
        events.publishEvent(new FriendsService.ListeningChanged(userId));
        for (SseEmitter emitter : open) {
            synchronized (emitter) {
                emitter.complete();
            }
        }
    }

    // AFTER_COMMIT (the default) so the re-read sees the new data, and a rolled-back change reaches no one.
    // fallbackExecution: most service methods aren't @Transactional (each repository call commits on its own);
    // for those the update runs right away, which is fine because they publish after their last write.
    // Only queues (see enqueue), so the request that made the change never waits on a slow client or a query.
    @TransactionalEventListener(fallbackExecution = true)
    public void onUpdate(Update update) {
        Set<Section> sections = update.sections();
        if (update.userIds() == null && sections.contains(Section.MATCHES)) {
            matchesStale.set(true);
            sections = EnumSet.copyOf(sections);
            sections.remove(Section.MATCHES);
        }
        enqueue(update.userIds(), sections);
    }

    // Sends the batched everyone-online MATCHES, at most once a period, and only if something changed since the last
    @Scheduled(fixedRate = MATCHES_PUSH_MILLIS)
    public void pushMatches() {
        if (!matchesStale.getAndSet(false)) return;
        compatibility.refresh();
        enqueue(null, Set.of(Section.MATCHES));
    }

    // Re-sends sections to users, for services that change in-memory state rather than publish an Update after a write
    public void refresh(Set<String> userIds, Set<Section> sections) {
        enqueue(userIds, sections);
    }

    // Sends each online user in userIds an event built for them, off the caller's thread. A null payload sends nothing.
    // ponytail: not queued per user like sections, so two quick sends to one user can arrive out of order; each
    // payload is built when it's sent, so the later one is still the fresher
    public void sendEach(Set<String> userIds, String eventName, Function<String, Object> payloadFor) {
        for (String userId : userIds) {
            if (!emitters.containsKey(userId)) continue;
            executor.execute(() -> {
                try {
                    Object payload = payloadFor.apply(userId);
                    Set<SseEmitter> open = emitters.get(userId);
                    if (payload == null || open == null) return;
                    SseEmitter.SseEventBuilder event = SseEmitter.event().name(eventName).data(payload);
                    for (SseEmitter emitter : open) {
                        send(userId, emitter, event);
                    }
                } catch (RuntimeException e) {
                    log.warn("{} event for user {} failed", eventName, userId, e);
                }
            });
        }
    }

    // userIds null means everyone with an open stream
    private void enqueue(Set<String> userIds, Set<Section> sections) {
        if (sections.isEmpty()) return;
        for (String userId : userIds == null ? emitters.keySet() : userIds) {
            // Offline users cost nothing
            if (!emitters.containsKey(userId)) continue;
            pending.merge(userId, EnumSet.copyOf(sections), (waiting, more) -> {
                waiting.addAll(more);
                return waiting;
            });
            if (scheduled.add(userId)) {
                executor.execute(() -> drain(userId));
            }
        }
    }

    // Sends what's pending for one user. Clearing `scheduled` and then re-checking `pending` means an update that
    // lands while this runs is either picked up here or schedules a new task, never lost
    private void drain(String userId) {
        do {
            Set<Section> sections = pending.remove(userId);
            try {
                if (sections != null) push(userId, sections);
            } catch (RuntimeException e) {
                // A failed load must not leave the user marked scheduled, or they'd never get another update
                log.warn("Live update for user {} failed", userId, e);
            }
            scheduled.remove(userId);
        } while (pending.containsKey(userId) && scheduled.add(userId));
    }

    private void push(String userId, Set<Section> sections) {
        Set<SseEmitter> open = emitters.get(userId);
        if (open == null) return;
        for (Section section : sections) {
            // One query per user and section, however many tabs they have open
            SseEmitter.SseEventBuilder event = event(section, load(userId, section));
            for (SseEmitter emitter : open) {
                send(userId, emitter, event);
            }
        }
    }

    // A comment line every 25 seconds keeps proxies from closing a quiet stream, and finds clients that left
    // without saying so (the write fails)
    @Scheduled(fixedRate = 25_000)
    public void heartbeat() {
        emitters.forEach((userId, open) -> {
            for (SseEmitter emitter : open) {
                send(userId, emitter, SseEmitter.event().comment("ping"));
            }
        });
    }

    // The same data the old REST endpoints returned, so the frontend can reuse its row code
    private Object load(String userId, Section section) {
        return switch (section) {
            case INVITES -> playlistMembers.retrievePlaylistInvites(userId);
            case RECENTS -> new RecentListeningResponse(playbackEvents.retrieveRecentPlaybacks(userId));
            case TOP_ARTISTS -> new TopArtistsResponse(users.findTopArtists(userId));
            case LIBRARY -> users.findLibrary(userId);
            case UPLOADS -> UploadedMusicPiecesResponse.of(musicPieces.findUploads(userId));
            case NOTIFICATIONS -> notifications.page(userId, null);
            case MATCHES -> compatibility.matches(userId);
            case LISTEN_ALONG -> listenAlong.getObject().state(userId);
            case LISTENERS -> listenAlong.getObject().listeners(userId);
        };
    }

    private static SseEmitter.SseEventBuilder event(Section section, Object payload) {
        return SseEmitter.event().name(section.eventName).data(payload);
    }

    private void send(String userId, SseEmitter emitter, SseEmitter.SseEventBuilder event) {
        try {
            // SseEmitter isn't safe to write from two threads at once (heartbeat vs update)
            synchronized (emitter) {
                emitter.send(event);
            }
        } catch (IOException | IllegalStateException e) {
            // IOException: client is gone. IllegalStateException: stream already completed.
            // Spring finishes the request itself, so just forget the emitter
            log.debug("Dropping event stream for user {}", userId, e);
            remove(userId, emitter);
        }
    }

    private void remove(String userId, SseEmitter emitter) {
        AtomicBoolean wentOffline = new AtomicBoolean();
        emitters.computeIfPresent(userId, (id, open) -> {
            open.remove(emitter);
            wentOffline.set(open.isEmpty());
            return open.isEmpty() ? null : open;
        });
        if (wentOffline.get()) {
            events.publishEvent(new FriendsService.ListeningChanged(userId));
        }
    }
}
