package com.aux_app.services;

import com.aux_app.entity.MusicPieceEntity;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

// What each user is listening to right now, as their player last reported it (PUT /api/users/me/now-playing).
// Only public pieces are kept, since friends see it. In memory on purpose: it's gone in minutes anyway, and a restart
// just shows everyone as not playing until their player reports again.
// An entry ends when the piece would have finished, or when the player reports a pause or a private piece. It isn't
// cleared when a live event stream closes (streams reconnect hourly, mid-song); readers show it only while the user
// is online (LiveEventService.isOnline), so a closed tab doesn't keep "playing".
@Service
public class NowPlayingService {

    // Covers buffering and the gap before the player reports the next piece
    static final long END_SLACK_SECONDS = 30;

    public record Listening(String publicMusicPieceId, Instant startedAt, Instant endsAt) {}

    // The last report and the piece before it, kept after the piece stops: for lastActiveAt, and so listening along
    // isn't ended by a listener's report that crossed the host's switch to the next piece (ListenAlongService)
    private record Activity(Instant lastReportAt, Instant lastEndsAt, String piece, @Nullable String previousPiece) {}

    // internal user id -> what they're playing
    private final Map<String, Listening> listening = new ConcurrentHashMap<>();
    // ponytail: one small entry per user who reported since the last restart; prune if that ever matters
    private final Map<String, Activity> activity = new ConcurrentHashMap<>();
    private final Clock clock;

    public NowPlayingService() {
        this(Clock.systemUTC());
    }

    NowPlayingService(Clock clock) {
        this.clock = clock;
    }

    // `positionSeconds` is how far into the piece the player is, so a seek or a resume moves the start time. Kept to
    // the millisecond, so a listener lines up with the host to within network delay
    public void update(String userId, MusicPieceEntity piece, double positionSeconds, boolean isPlaying) {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        long lengthMillis = piece.getDurationSeconds() == null ? 0 : piece.getDurationSeconds() * 1000L;
        long positionMillis = Math.clamp(Math.round(positionSeconds * 1000), 0, lengthMillis);
        Instant naturalEnd = now.plusMillis(lengthMillis - positionMillis);
        activity.compute(userId, (id, last) -> {
            String previous = last == null ? null
                    : last.piece().equals(piece.getPublicId()) ? last.previousPiece() : last.piece();
            return new Activity(now, isPlaying ? naturalEnd : now, piece.getPublicId(), previous);
        });

        if (!isPlaying || !Boolean.TRUE.equals(piece.getIsPublic())) {
            listening.remove(userId);
            return;
        }
        listening.put(userId, new Listening(
                piece.getPublicId(),
                now.minusMillis(positionMillis),
                naturalEnd.plusSeconds(END_SLACK_SECONDS)
        ));
    }

    public void clear(String userId) {
        listening.remove(userId);
    }

    // Null when they aren't playing anything public
    public @Nullable Listening current(String userId) {
        Listening entry = listening.get(userId);
        if (entry == null) return null;
        if (clock.instant().isAfter(entry.endsAt())) {
            listening.remove(userId, entry);
            return null;
        }
        return entry;
    }

    // When their piece ended (or will, capped at now) or their player last reported, whichever is later. Null if
    // they haven't reported since the last restart
    public @Nullable Instant lastActiveAt(String userId) {
        Activity last = activity.get(userId);
        if (last == null) return null;
        Instant now = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        Instant ended = last.lastEndsAt().isAfter(now) ? now : last.lastEndsAt();
        return ended.isAfter(last.lastReportAt()) ? ended : last.lastReportAt();
    }

    // Public ids of the last piece they reported and the one before it, private pieces too
    public Set<String> recentPieces(String userId) {
        Activity last = activity.get(userId);
        if (last == null) return Set.of();
        return last.previousPiece() == null ? Set.of(last.piece()) : Set.of(last.piece(), last.previousPiece());
    }
}
