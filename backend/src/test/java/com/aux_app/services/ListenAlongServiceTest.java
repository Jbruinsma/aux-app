package com.aux_app.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.aux_app.dto.users.ListeningAudience;
import com.aux_app.dto.users.OnboardingStep;
import com.aux_app.entity.FollowId;
import com.aux_app.entity.MusicPieceEntity;
import com.aux_app.entity.UserEntity;
import com.aux_app.error.AuxException;
import com.aux_app.repository.FollowRepository;
import com.aux_app.repository.MusicPieceRepository;
import com.aux_app.repository.UserRepository;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

// Who may start listening along, and what ends it
class ListenAlongServiceTest {

    private final UserRepository users = mock(UserRepository.class);
    private final FollowRepository follows = mock(FollowRepository.class);
    private final NowPlayingService nowPlaying = new NowPlayingService();
    private final LiveEventService live = mock(LiveEventService.class);
    private final Set<String> online = new HashSet<>();
    private final Set<FollowId> followPairs = new HashSet<>();
    private final Map<String, UserEntity> byName = new HashMap<>();
    private final ListenAlongService service = new ListenAlongService(users, follows, mock(MusicPieceRepository.class),
            nowPlaying, live, mock(FriendsService.class),
            mock(org.springframework.context.ApplicationEventPublisher.class));

    private final UserEntity amy = user("amy");
    private final UserEntity ben = user("ben");
    private final UserEntity cal = user("cal");

    ListenAlongServiceTest() {
        when(live.isOnline(any())).thenAnswer(a -> online.contains(a.<String>getArgument(0)));
        when(follows.existsById(any())).thenAnswer(a -> followPairs.contains(a.<FollowId>getArgument(0)));
        when(users.findByUsernameIgnoreCase(any())).thenAnswer(a -> byName.get(a.<String>getArgument(0)));
        when(users.findById(any())).thenAnswer(a -> Optional.ofNullable(byName.get(a.<String>getArgument(0))));
        when(users.existsById(any())).thenAnswer(a -> byName.containsKey(a.<String>getArgument(0)));
        friends(amy, ben);
        friends(ben, cal);
        friends(cal, amy);
        online.addAll(Set.of("amy", "ben", "cal"));
    }

    @Test
    void whoMayStart() {
        UserEntity dan = user("dan");
        assertEquals("FRIEND_NOT_FOUND", code(() -> service.start(amy, "dan"))); // not a friend
        assertEquals("FRIEND_NOT_FOUND", code(() -> service.start(amy, "amy")));
        assertEquals("FRIEND_NOT_FOUND", code(() -> service.start(amy, "nobody")));
        // EVERYONE opens it to non-friends too
        dan.setListeningPrivacy(ListeningAudience.EVERYONE, ListeningAudience.EVERYONE);
        assertEquals("dan", service.start(amy, "dan").username());
        // A friend who turned it off
        ben.setListeningPrivacy(ListeningAudience.FRIENDS, ListeningAudience.NO_ONE);
        assertEquals("LISTEN_ALONG_OFF", code(() -> service.start(amy, "ben")));
    }

    @Test
    void noLoopsOrChains() {
        service.start(amy, "ben");
        assertEquals("LISTENING_ALONG_WITH_YOU", code(() -> service.start(ben, "amy")));
        // amy is following ben, so cal can't follow amy
        assertEquals("HOST_LISTENING_ALONG", code(() -> service.start(cal, "amy")));
        assertEquals("ben", service.hostUsername("amy"));
        assertNull(service.hostUsername("ben"));

        // ben goes to listen along with cal: amy would be two steps behind, so her session ends
        service.start(ben, "cal");
        assertEquals("HOST_LISTENING_ALONG", service.state("amy").endedReason());
        assertEquals("cal", service.state("ben").username());
    }

    @Test
    void playingSomethingElseEndsItButFollowingDoesNot() {
        nowPlaying.update("ben", piece("m_1"), 0, true);
        service.start(amy, "ben");
        service.onReport("amy", "m_1", true);
        nowPlaying.update("ben", piece("m_2"), 0, true);
        service.onReport("amy", "m_1", true); // crossed ben's switch
        service.onReport("amy", "m_9", false); // a pause of anything
        assertEquals("ben", service.state("amy").username());

        service.onReport("amy", "m_9", true);
        assertEquals("STOPPED", service.state("amy").endedReason());
        assertNull(service.state("amy").endedReason()); // sent once
    }

    @Test
    void privacyAndOfflineEndIt() {
        service.start(amy, "ben");
        ben.setListeningPrivacy(ListeningAudience.NO_ONE, ListeningAudience.FRIENDS);
        service.recheck("ben", ListenAlongService.EndedReason.FRIEND_TURNED_OFF);
        assertEquals("FRIEND_TURNED_OFF", service.state("amy").endedReason());

        service.start(amy, "cal");
        online.remove("amy");
        service.sweep(); // first sweep only notices
        assertEquals("cal", service.state("amy").username());
        service.sweep();
        assertEquals("OFFLINE", service.state("amy").endedReason());
    }

    private void friends(UserEntity a, UserEntity b) {
        followPairs.add(new FollowId(a.getUserId(), b.getUserId()));
        followPairs.add(new FollowId(b.getUserId(), a.getUserId()));
    }

    private UserEntity user(String name) {
        UserEntity user = new UserEntity(name, name + "@x", "x", OnboardingStep.DONE);
        user.setUsername(name);
        byName.put(name, user);
        return user;
    }

    private static MusicPieceEntity piece(String publicId) {
        MusicPieceEntity piece = mock(MusicPieceEntity.class);
        when(piece.getIsPublic()).thenReturn(true);
        when(piece.getDurationSeconds()).thenReturn(200);
        when(piece.getPublicId()).thenReturn(publicId);
        return piece;
    }

    private static String code(Runnable call) {
        return assertThrows(AuxException.class, call::run).getDetails().code();
    }
}
