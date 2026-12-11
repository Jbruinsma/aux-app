package com.aux_app.controller;

import com.aux_app.dto.music_piece.MusicPiecePage;
import com.aux_app.dto.users.*;
import com.aux_app.repository.FollowRepository;
import com.aux_app.repository.MusicPieceRepository;
import com.aux_app.repository.ProfileDetailsRepository;
import com.aux_app.repository.UserPlayPreferencesRepository;
import com.aux_app.services.AccountService;
import com.aux_app.services.LiveEventService;
import com.aux_app.services.PlaybackEventService;
import com.aux_app.services.ProfileListeningService;
import com.aux_app.services.SessionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import com.aux_app.auth.CurrentUser;
import com.aux_app.auth.OnboardingUser;
import com.aux_app.auth.OptionalCurrentUser;
import com.aux_app.entity.ProfileDetailsEntity;
import com.aux_app.entity.UserEntity;
import com.aux_app.entity.UserPlayPreferencesEntity;
import com.aux_app.error.AuxException;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;

import com.aux_app.dto.users.FollowsVisibility;
import com.aux_app.dto.users.FollowsVisibilityUpdate;
import com.aux_app.repository.UserRepository;
import com.aux_app.services.FollowListService;
import com.aux_app.services.FollowService;
import com.aux_app.services.FriendsService;
import com.aux_app.services.ListenAlongService;
import com.aux_app.services.OnboardingService;
import com.aux_app.services.UploadService;
import com.aux_app.services.UsernameService;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private static final int MAX_FRIENDS_LIMIT = 50;
    private static final int MAX_ACTIVITY_LIMIT = 50;

    private static final int UPLOAD_PAGE_SIZE = 50;

    private final UserRepository users;
    private final MusicPieceRepository musicPieces;
    private final ProfileDetailsRepository profileDetails;
    private final UserPlayPreferencesRepository playPreferences;
    private final UploadService uploads;
    private final OnboardingService onboarding;
    private final UsernameService usernames;
    private final PlaybackEventService playbackEventService;
    private final SessionService sessions;
    private final LiveEventService liveEvents;
    private final FollowRepository follows;
    private final ProfileListeningService listening;
    private final AccountService accounts;
    private final ApplicationEventPublisher events;
    private final FriendsService friends;
    private final FollowListService followLists;
    private final FollowService followService;
    private final ListenAlongService listenAlong;

    public UserController(
            UserRepository users,
            MusicPieceRepository musicPieces,
            ProfileDetailsRepository profileDetails,
            UserPlayPreferencesRepository playPreferences,
            UploadService uploads,
            OnboardingService onboarding,
            UsernameService usernames,
            PlaybackEventService playbackEventService,
            SessionService sessions,
            LiveEventService liveEvents,
            FollowRepository follows,
            ProfileListeningService listening,
            AccountService accounts,
            ApplicationEventPublisher events,
            FriendsService friends,
            FollowListService followLists,
            FollowService followService,
            ListenAlongService listenAlong
    ) {
        this.listenAlong = listenAlong;
        this.users = users;
        this.musicPieces = musicPieces;
        this.profileDetails = profileDetails;
        this.playPreferences = playPreferences;
        this.uploads = uploads;
        this.onboarding = onboarding;
        this.usernames = usernames;
        this.playbackEventService = playbackEventService;
        this.sessions = sessions;
        this.liveEvents = liveEvents;
        this.follows = follows;
        this.listening = listening;
        this.accounts = accounts;
        this.events = events;
        this.friends = friends;
        this.followLists = followLists;
        this.followService = followService;
    }

    @GetMapping("/check-username/{username}")
    @Operation(
            summary = "Check if a username is taken",
            description = "Public. `exists` is true when an account already has this username, ignoring case (`MO` is taken if `mo` exists), or when the username is reserved (e.g. `admin`, `settings`). Does not check the username format."
    )
    @ApiResponse(responseCode = "200", description = "OK")
    public UserExistance checkUsernameExists(@Parameter(description = "Username to check, case-insensitive", example = "justin") @PathVariable String username) {
        return new UserExistance(usernames.isTaken(username));
    }

    @GetMapping("/onboarding/status")
    @Operation(
            summary = "Get the current onboarding step",
            description = "Returns the step the user must complete next. `DONE` means onboarding is finished."
    )
    @ApiResponse(responseCode = "200", description = "OK")
    public OnboardingStep getOnboardingStatus(@OnboardingUser UserEntity user) {
        return onboarding.currentStep(user);
    }

    @PostMapping(value = "/onboarding/step", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Complete an onboarding step",
            description = """
                    Steps must be completed in order (USERNAME, PFP). Send the step the user is currently on.
                    - `step=USERNAME`: also send form field `username` (3-16 chars: letters, numbers, underscore). Kept as typed, but
                      unique ignoring case: `MO` is taken if `mo` exists.
                    - `step=PFP`: also send multipart field `file` (same rules as PUT /me/profile-picture).
                    Returns the updated user; `onboardingStep` is the next step, or `DONE` when finished.
                    """
    )
    @ApiResponse(responseCode = "200", description = "Step accepted; body is the updated user")
    @ApiResponse(responseCode = "400", description = "Missing or unknown `step`, wrong step, bad username, or unreadable or too small image (codes REQUEST_FAILED, WRONG_ONBOARDING_STEP, INVALID_ONBOARDING_STEP, INVALID_USERNAME, INAPPROPRIATE_USERNAME, INVALID_IMAGE, IMAGE_TOO_SMALL)")
    @ApiResponse(responseCode = "409", description = "Username taken (code USERNAME_TAKEN)")
    @ApiResponse(responseCode = "413", description = "Image over 5MB or 25 megapixels (code IMAGE_TOO_LARGE), or file over 32MB (code REQUEST_FAILED)")
    @ApiResponse(responseCode = "415", description = "Image is not a JPEG or PNG (code UNSUPPORTED_IMAGE_TYPE)")
    public UserSummary completeOnboardingStep(
            @OnboardingUser UserEntity user,
            @Parameter(description = "The step the user is currently on") @RequestParam OnboardingStep step,
            @Parameter(description = "Picture for the PFP step: JPEG or PNG; ignored for USERNAME") @RequestParam(value = "file", required = false) MultipartFile file,
            @Parameter(description = "Username for the USERNAME step; ignored for PFP", example = "justin") @RequestParam(required = false) String username
    ) {
        return UserSummary.of(onboarding.completeStep(user, step, file, username));
    }

    @GetMapping("/profile/{username}")
    @Operation(
            summary = "Get a user's profile",
            description = """
                    This will be a public endpoint. The playlists returned depend on who is asking:
                    - If the person who makes the request is the profile owner: returns public AND private playlists.
                    - If anyone else makes the request, or there is no token: returns public playlists only.
                    `isMe` in the response is true when the caller is the profile owner.
                    For a signed-in caller viewing someone else, `compatibility`, `sharedArtists` and `sharedTags` hold
                    their musical compatibility (see the `matches` event of `GET /api/users/me/events`). They're null
                    when signed out, on the caller's own profile, or when either user has no plays or favorites yet.
                    `recentPlays`, `topArtists`, `topAlbums` and `favoriteArtists` fill the profile's listening
                    sections, so the page needs no other call for them. Only pieces the caller can play show up or
                    count. They (and the compatibility) are cached per caller for up to 2 minutes, and refreshed as
                    soon as the owner or the caller plays something or changes a favorite, so loading the profile
                    again (say after a follow) is cheap.
                    `nowPlaying` and `canListenAlong` follow the user's listening privacy (`PUT /api/users/me/listening-privacy`):
                    `nowPlaying` is null unless their `listeningVisibility` includes the caller, and `canListenAlong` is
                    true when their `listenAlongAudience` does too. While listening along with someone who isn't a friend,
                    check `GET /api/users/{username}/now-playing` rather than reloading the profile.
                    Maybe add a `public view` switch in the frontend so the owner can toggle between views (do not make separate API calls).
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "404", description = "User not found (code USER_NOT_FOUND)")
    public UserProfile retrieveProfile(
            @Parameter(description = "Username of the profile owner", example = "justin") @PathVariable String username,
            @OptionalCurrentUser UserEntity user
    ) {
        UserEntity owner = users.findByUsernameIgnoreCase(username);
        UserProfile userProfile = owner == null ? null : users.findProfile(username, user == null ? null : user.getUserId());

        if (userProfile == null) {
            throw new AuxException(
                    HttpStatus.NOT_FOUND,
                    "USER_NOT_FOUND",
                    "User not found",
                    "username"
            );
        }

        ProfileListeningService.Listening sections = listening.get(owner, user);
        String userId = user == null ? null : user.getUserId();
        return userProfile.withListening(sections.recentPlays(), sections.topArtists(), sections.topAlbums(),
                        sections.favoriteArtists(), sections.compatibility())
                .withNowPlaying(owner.getPublicId(), listenAlong.nowPlayingFor(owner, userId),
                        listenAlong.canListenAlong(owner, userId), listenAlong.listeningAlongWithFor(owner, userId),
                        FriendsService.serverTime());
    }

    @GetMapping("/{username}/now-playing")
    @Operation(
            summary = "Get what a user is playing",
            description = """
                    Public; a token is optional. The profile's `nowPlaying`, `canListenAlong`, `listeningAlongWith` and `serverTime` on their
                    own, for checking every few seconds while listening along with someone who isn't a friend (friends
                    come in the `listen-along` event).
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "404", description = "User not found (code USER_NOT_FOUND)")
    public UserNowPlaying getNowPlaying(
            @Parameter(description = "Username", example = "getty") @PathVariable String username,
            @OptionalCurrentUser UserEntity user
    ) {
        UserEntity owner = users.findByUsernameIgnoreCase(username);
        if (owner == null) {
            throw new AuxException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found", "username");
        }
        String userId = user == null ? null : user.getUserId();
        return new UserNowPlaying(listenAlong.nowPlayingFor(owner, userId), listenAlong.canListenAlong(owner, userId),
                listenAlong.listeningAlongWithFor(owner, userId), FriendsService.serverTime());
    }

    @GetMapping("/{username}/music-pieces")
    @Operation(summary = "List a user's uploads", description = """
            Public. Lists public uploads and includes private uploads for their owner. Newest first, 50 per page.
            Send nextCursor back as cursor to load the next page. Each upload includes its all-time play count.
            """)
    @ApiResponse(responseCode = "200", description = "OK; musicPieces is empty when the caller can see no uploads")
    @ApiResponse(responseCode = "400", description = "Bad cursor (code INVALID_FIELD)")
    @ApiResponse(responseCode = "404", description = "User not found (code USER_NOT_FOUND)")
    public MusicPiecePage getUserMusicPieces(
            @Parameter(description = "Username of the profile owner", example = "justin") @PathVariable String username,
            @Parameter(description = "nextCursor from the previous page") @RequestParam(required = false) String cursor,
            @OptionalCurrentUser UserEntity user
    ) {
        UserEntity owner = users.findByUsernameIgnoreCase(username);
        if (owner == null) {
            throw new AuxException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "User not found", "username");
        }
        int offset = OffsetCursor.parse(cursor);
        String userId = user == null ? null : user.getUserId();
        return OffsetCursor.page(musicPieces.findProfileUploads(owner.getUserId(), userId, UPLOAD_PAGE_SIZE + 1, offset),
                offset, UPLOAD_PAGE_SIZE);
    }

    @PutMapping("/{username}/follow")
    @Operation(summary = "Follow a user", description = """
            The caller follows `username`. Does nothing if they already follow them. Otherwise `username` gets a
            `NEW_FOLLOWER` notification; following them again after an unfollow moves that one notification to the
            top, unread, rather than adding another.
            """)
    @ApiResponse(responseCode = "204", description = "Following")
    @ApiResponse(responseCode = "400", description = "Following yourself (code INVALID_FIELD)")
    @ApiResponse(responseCode = "404", description = "User not found (code USER_NOT_FOUND)")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void follow(
            @Parameter(description = "Username to follow", example = "justin") @PathVariable String username,
            @CurrentUser UserEntity user
    ) {
        followService.follow(user, username);
    }

    @GetMapping("/{username}/followers")
    @Operation(
            summary = "List a user's followers",
            description = """
                    Public; the token is optional. Newest follow first, 50 per page. Pass `nextCursor` back as `cursor`
                    for the next page; it is null on the last page. `isFollowing` is true when the caller follows that
                    user and `followsMe` when that user follows the caller; both are false without a token.
                    Only users who finished onboarding are listed. The user's `followsVisibility` decides who may
                    see the list (`canViewFollows` on their profile); they can always see their own.
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "Bad cursor (code INVALID_FIELD)")
    @ApiResponse(responseCode = "403", description = "The user's follows visibility leaves the caller out (code FOLLOWS_HIDDEN)")
    @ApiResponse(responseCode = "404", description = "User not found (code USER_NOT_FOUND)")
    public FollowListPage followers(
            @Parameter(description = "Username whose followers to list", example = "justin") @PathVariable String username,
            @Parameter(description = "`nextCursor` of the previous page; leave out for the first page") @RequestParam(required = false) String cursor,
            @OptionalCurrentUser UserEntity user
    ) {
        return followLists.followers(username, user, cursor);
    }

    @GetMapping("/{username}/following")
    @Operation(
            summary = "List the users a user follows",
            description = """
                    Public; the token is optional. Newest follow first, 50 per page. Pass `nextCursor` back as `cursor`
                    for the next page; it is null on the last page. `isFollowing` is true when the caller follows that
                    user and `followsMe` when that user follows the caller; both are false without a token.
                    Only users who finished onboarding are listed. The user's `followsVisibility` decides who may
                    see the list (`canViewFollows` on their profile); they can always see their own.
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "Bad cursor (code INVALID_FIELD)")
    @ApiResponse(responseCode = "403", description = "The user's follows visibility leaves the caller out (code FOLLOWS_HIDDEN)")
    @ApiResponse(responseCode = "404", description = "User not found (code USER_NOT_FOUND)")
    public FollowListPage following(
            @Parameter(description = "Username whose followed users to list", example = "justin") @PathVariable String username,
            @Parameter(description = "`nextCursor` of the previous page; leave out for the first page") @RequestParam(required = false) String cursor,
            @OptionalCurrentUser UserEntity user
    ) {
        return followLists.following(username, user, cursor);
    }

    @DeleteMapping("/{username}/follow")
    @Operation(summary = "Unfollow a user", description = "The caller unfollows `username`. Does nothing if they didn't follow them or the user doesn't exist.")
    @ApiResponse(responseCode = "204", description = "Not following")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unfollow(
            @Parameter(description = "Username to unfollow", example = "justin") @PathVariable String username,
            @CurrentUser UserEntity user
    ) {
        follows.unfollow(user.getUserId(), username);
        // MATCHES: they can be matched again. NOTIFICATIONS: a NEW_FOLLOWER from them loses followingBack
        events.publishEvent(new LiveEventService.Update(Set.of(user.getUserId()),
                Set.of(LiveEventService.Section.MATCHES, LiveEventService.Section.NOTIFICATIONS)));
        // Either of them may have been listening along with the other on the strength of this follow
        UserEntity target = users.findByUsernameIgnoreCase(username);
        if (target != null) {
            listenAlong.recheck(target.getUserId(), ListenAlongService.EndedReason.NOT_FRIENDS);
            listenAlong.recheck(user.getUserId(), ListenAlongService.EndedReason.NOT_FRIENDS);
        }
    }

    @GetMapping("/settings")
    @Operation(
            summary = "Get the caller's settings",
            description = """
                    Everything the settings page needs in one call: `email`, `username`, picture and banner URLs,
                    `profileDetails`, `followsVisibility`, `listeningVisibility` and `listenAlongAudience`. Every
                    `profileDetails` field is null until the user fills it in.
                    """
    )
    @ApiResponse(responseCode = "200", description = "OK")
    public UserSettings retrieveSettings(
            @CurrentUser UserEntity user
    ) {
        ProfileDetailsEntity saved = this.profileDetails.findByUserId(user.getUserId());
        ProfileDetails details = saved == null
                ? new ProfileDetails(null, null, null, null)
                : new ProfileDetails(saved.getDisplayName(), saved.getCountry(), saved.getWebsite(), saved.getAbout());

        return new UserSettings(
                user.getEmail(),
                user.getUsername(),
                user.getProfilePictureUrl(),
                user.getBannerUrl(),
                details,
                user.getFollowsVisibility(),
                user.getListeningVisibility(),
                user.getListenAlongAudience()
        );
    }

    @PutMapping("/me/listening-privacy")
    @Operation(
            summary = "Choose who can see what the caller plays, and who can listen along",
            description = """
                    JSON body, either field or both; a missing one keeps its value. Each is one of `EVERYONE`,
                    `FOLLOWERS` (people who follow the caller), `FOLLOWING` (people the caller follows, even if they
                    don't follow back), `FRIENDS` (both ways; the default) or `NO_ONE`.
                    - `listeningVisibility`: who sees the caller's `nowPlaying`, `lastPlayed` and `lastActiveAt` on
                      `GET /api/users/me/friends`, in the `friends` and `listen-along` events, and on their profile.
                      Anyone else gets null for them.
                    - `listenAlongAudience`: who can listen along. Nobody outside `listeningVisibility` can, whatever
                      this says.
                    Turning either down ends the listening along of anyone it no longer includes (`endedReason`
                    `FRIEND_TURNED_OFF`). Returns both saved values.
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "Unknown value (code INVALID_FIELD), or unreadable body (code MALFORMED_BODY)")
    public ListeningPrivacy updateListeningPrivacy(
            @CurrentUser UserEntity user,
            @RequestBody ListeningPrivacy update
    ) {
        ListeningAudience visibility = update.listeningVisibility() == null ? user.getListeningVisibility()
                : parseAudience(update.listeningVisibility(), "listeningVisibility");
        ListeningAudience audience = update.listenAlongAudience() == null ? user.getListenAlongAudience()
                : parseAudience(update.listenAlongAudience(), "listenAlongAudience");
        user.setListeningPrivacy(visibility, audience);
        users.save(user);
        listenAlong.recheck(user.getUserId(), ListenAlongService.EndedReason.FRIEND_TURNED_OFF);
        // Friends' rows show the new visibility and canListenAlong
        events.publishEvent(new FriendsService.ListeningChanged(user.getUserId()));
        return new ListeningPrivacy(visibility.name(), audience.name());
    }

    private static ListeningAudience parseAudience(String value, String field) {
        ListeningAudience audience = ListeningAudience.parse(value);
        if (audience == null) {
            throw new AuxException(HttpStatus.BAD_REQUEST, "INVALID_FIELD",
                    field + " must be EVERYONE, FOLLOWERS, FOLLOWING, FRIENDS or NO_ONE", field);
        }
        return audience;
    }

    @PutMapping("/me/follows-visibility")
    @Operation(
            summary = "Choose who can see the caller's follows",
            description = """
                    JSON body: `followsVisibility`, one of `EVERYONE` (default), `FRIENDS` (people who follow each
                    other with the caller) or `NO_ONE` (only the caller). Decides who can open the caller's followers
                    and following lists, and `canViewFollows` on their profile. The counts show to everyone either
                    way. Returns the saved value; read it back with `GET /api/users/settings`.
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "Missing or unknown `followsVisibility` (code INVALID_FIELD), or unreadable body (code MALFORMED_BODY)")
    public FollowsVisibilityUpdate updateFollowsVisibility(
            @CurrentUser UserEntity user,
            @RequestBody FollowsVisibilityUpdate update
    ) {
        FollowsVisibility visibility = parseFollowsVisibility(update.followsVisibility());
        user.setFollowsVisibility(visibility);
        users.save(user);
        return new FollowsVisibilityUpdate(visibility.name());
    }

    private static FollowsVisibility parseFollowsVisibility(String value) {
        if (value != null) {
            for (FollowsVisibility visibility : FollowsVisibility.values()) {
                if (visibility.name().equals(value)) {
                    return visibility;
                }
            }
        }
        throw new AuxException(HttpStatus.BAD_REQUEST, "INVALID_FIELD",
                "followsVisibility must be EVERYONE, FRIENDS or NO_ONE", "followsVisibility");
    }

    @GetMapping("/me/friends")
    @Operation(
            summary = "List the caller's friends and what they're listening to",
            description = """
                    Friends are users the caller follows who follow them back. Query params: `limit` (1 to 50,
                    default 20) and `offset` (default 0); `totalResults` counts every friend, not just this page.
                    Online friends come first, then the rest by their most recent listen (`nowPlaying`, else
                    `lastPlayed`), friends who've played nothing last, then by username. Only public pieces are ever
                    shown, so a friend playing a private piece looks paused. The order follows live state, so a friend
                    can move between pages while they're being read.
                    `nowPlaying` comes from what friends' players report with `PUT /api/users/me/now-playing`; the
                    position is `serverTime` minus `nowPlaying.at`, both to the millisecond, so a phone's clock being
                    off doesn't matter. A friend whose `listeningVisibility` is `NO_ONE` shows null `nowPlaying`,
                    `lastPlayed` and `lastActiveAt`; `canListenAlong` is false when their `listenAlongAudience` leaves
                    the caller out. Changes after this arrive as `friends` events on `GET /api/users/me/events`.
                    """)
    @ApiResponse(responseCode = "200", description = "OK; `friends` is empty if the caller has none")
    @ApiResponse(responseCode = "400", description = "limit outside 1 to 50 (code INVALID_LIMIT) or negative offset (code INVALID_OFFSET)")
    public FriendsResponse retrieveFriends(
            @CurrentUser UserEntity user,
            @Parameter(description = "Friends per page, 1 to 50", example = "20") @RequestParam(defaultValue = "20") int limit,
            @Parameter(description = "Friends to skip", example = "0") @RequestParam(defaultValue = "0") int offset
    ) {
        if (limit < 1 || limit > MAX_FRIENDS_LIMIT) {
            throw new AuxException(HttpStatus.BAD_REQUEST, "INVALID_LIMIT",
                    "limit must be between 1 and " + MAX_FRIENDS_LIMIT, "limit");
        }
        if (offset < 0) {
            throw new AuxException(HttpStatus.BAD_REQUEST, "INVALID_OFFSET", "offset must not be negative", "offset");
        }
        return friends.list(user, limit, offset);
    }

    @GetMapping("/me/friends/activity")
    @Operation(
            summary = "List what the caller's friends have been playing",
            description = """
                    The latest counted plays by the caller's friends, newest first: several per friend, unlike
                    `lastPlayed` in `GET /api/users/me/friends`. A friend who plays a piece again moves it up rather
                    than adding it twice. Only public pieces are shown, and nothing from a friend whose
                    `listeningVisibility` is `NO_ONE`. Query param: `limit` (1 to 50, default 20). No paging.
                    """)
    @ApiResponse(responseCode = "200", description = "OK; `activity` is empty if there's nothing to show")
    @ApiResponse(responseCode = "400", description = "limit outside 1 to 50 (code INVALID_LIMIT)")
    public FriendActivityResponse retrieveFriendActivity(
            @CurrentUser UserEntity user,
            @Parameter(description = "Plays to return, 1 to 50", example = "20") @RequestParam(defaultValue = "20") int limit
    ) {
        if (limit < 1 || limit > MAX_ACTIVITY_LIMIT) {
            throw new AuxException(HttpStatus.BAD_REQUEST, "INVALID_LIMIT",
                    "limit must be between 1 and " + MAX_ACTIVITY_LIMIT, "limit");
        }
        return friends.activity(user, limit);
    }

    @PutMapping("/me/now-playing")
    @Operation(
            summary = "Report what the caller's player is doing",
            description = """
                    Shown to the caller's friends as `nowPlaying` in `GET /api/users/me/friends`. Send it when a piece
                    starts playing, on pause and resume, and after a seek. Not on `/stream`: the player fetches
                    streams ahead of time. It lasts until the piece would end at that position (plus 30 seconds), the
                    next report, or the caller going offline (no open `GET /me/events` stream).
                    `isPlaying: false` clears it, and so does a private or unknown piece, without an error.
                    `positionSeconds` may have a fraction; it's kept to the millisecond.
                    While the caller is listening along with someone, reports of what that user is playing (or just
                    played) keep it going; playing any other piece ends it (`endedReason` `STOPPED`). Pauses never do.
                    """)
    @ApiResponse(responseCode = "204", description = "Saved")
    @ApiResponse(responseCode = "400", description = "Missing or bad field (code INVALID_FIELD)")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateNowPlaying(@CurrentUser UserEntity user, @Valid @RequestBody NowPlayingUpdate update) {
        listenAlong.onReport(user.getUserId(), update.musicPieceId(), update.isPlaying());
        friends.updateNowPlaying(user, update.musicPieceId(), update.positionSeconds(), update.isPlaying());
    }

    @PutMapping("/me/listen-along")
    @Operation(
            summary = "Start listening along with someone",
            description = """
                    JSON body: `username`. Replaces any earlier listening along of the caller. The caller must be in
                    the user's `listeningVisibility` and `listenAlongAudience` (both `FRIENDS` by default; with
                    `EVERYONE` it works from their profile without following them). Returns the same body as the
                    `listen-along` event of `GET /api/users/me/events`, which then follows every change (new piece,
                    pause, resume, seek) until it ends: on `DELETE /api/users/me/listen-along`, when the caller plays
                    something else (`PUT /api/users/me/now-playing`), when the user's privacy or a follow change
                    leaves the caller out, or when the caller stays offline (no open event stream) for about 30
                    seconds. The user gets a `listeners` event.
                    No chains: someone listening along can't be listened along with, and anyone listening along with
                    the caller is stopped (`endedReason` `HOST_LISTENING_ALONG`) when the caller starts.
                    """)
    @ApiResponse(responseCode = "200", description = "Listening along")
    @ApiResponse(responseCode = "400", description = "Missing `username` (code INVALID_FIELD)")
    @ApiResponse(responseCode = "403", description = "A friend whose privacy leaves the caller out (code LISTEN_ALONG_OFF)")
    @ApiResponse(responseCode = "404", description = "No such user, the caller themselves, or someone who isn't a friend and whose privacy leaves the caller out (code FRIEND_NOT_FOUND)")
    @ApiResponse(responseCode = "409", description = "They're listening along with the caller (code LISTENING_ALONG_WITH_YOU), or with someone else (code HOST_LISTENING_ALONG)")
    public ListenAlong startListenAlong(@CurrentUser UserEntity user, @Valid @RequestBody ListenAlongStart start) {
        return listenAlong.start(user, start.username());
    }

    @DeleteMapping("/me/listen-along")
    @Operation(summary = "Stop listening along", description = "Ends the caller's listening along (`endedReason` `STOPPED`). Does nothing if there's none.")
    @ApiResponse(responseCode = "204", description = "Stopped")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stopListenAlong(@CurrentUser UserEntity user) {
        listenAlong.stop(user.getUserId());
    }

    @PutMapping(value = "/me/profile-picture", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Replace the caller's profile picture",
            description = """
                    Multipart field `file`: a JPEG or PNG, at most 5MB and 25 megapixels, at least 256x256.
                    Send the original image; do NOT crop it on the frontend. The server applies EXIF rotation,
                    center-crops to a square, resizes to at most 1024x1024, and stores it as WebP.
                    Returns the new public URL.
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "Missing `file` part (code REQUEST_FAILED), or empty, unreadable or too small image (codes INVALID_IMAGE, IMAGE_TOO_SMALL)")
    @ApiResponse(responseCode = "413", description = "Over 5MB or 25 megapixels (code IMAGE_TOO_LARGE), or file over 32MB (code REQUEST_FAILED)")
    @ApiResponse(responseCode = "415", description = "Not a JPEG or PNG (code UNSUPPORTED_IMAGE_TYPE)")
    public ProfilePictureUpdate updateProfilePicture(
            @CurrentUser UserEntity user,
            @Parameter(description = "Image file, JPEG or PNG") @RequestParam("file") MultipartFile file
    ) {
        return new ProfilePictureUpdate(uploads.replaceProfilePicture(user, file));
    }

    @PutMapping(value = "/me/banner", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Operation(
            summary = "Replace the caller's banner image",
            description = """
                    Multipart field `file`: the ORIGINAL JPEG or PNG (do not crop on the frontend), at most 5MB and
                    25 megapixels, at least 600x200. Plus `cropX`, `cropY`, `cropWidth`, `cropHeight`: the 3:1 area
                    the user framed, in pixels of the original image as displayed (after EXIF rotation).
                    The server crops to that area, resizes down to at most 1500x500 (never upscales), and stores it
                    as WebP. Returns the new public URL.
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "Missing, unreadable or too small image, or missing or bad crop (codes INVALID_IMAGE, IMAGE_TOO_SMALL, INVALID_CROP, REQUEST_FAILED)")
    @ApiResponse(responseCode = "413", description = "Over 5MB or 25 megapixels (code IMAGE_TOO_LARGE), or file over 32MB (code REQUEST_FAILED)")
    @ApiResponse(responseCode = "415", description = "Not a JPEG or PNG (code UNSUPPORTED_IMAGE_TYPE)")
    public BannerUpdate updateBanner(
            @CurrentUser UserEntity user,
            @Parameter(description = "Image file, JPEG or PNG") @RequestParam("file") MultipartFile file,
            @Parameter(description = "Left edge of the crop area, in pixels of the original image") @RequestParam int cropX,
            @Parameter(description = "Top edge of the crop area, in pixels of the original image") @RequestParam int cropY,
            @Parameter(description = "Width of the crop area, in pixels") @RequestParam int cropWidth,
            @Parameter(description = "Height of the crop area, in pixels") @RequestParam int cropHeight
    ) {
        return new BannerUpdate(uploads.replaceBanner(user, file, cropX, cropY, cropWidth, cropHeight));
    }

    @PutMapping("/me/profile-details")
    @Operation(
            summary = "Replace the caller's profile details",
            description = """
                    Full replace. Every field is optional: a missing, null, empty or whitespace-only value clears it.
                    Strings are trimmed. `website` must be an http(s) URL. Returns the saved details.
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "A field is too long or too short, `website` is not an http(s) URL, or `country` is unknown (codes INVALID_FIELD, MALFORMED_BODY)")
    public ProfileDetails updateProfileDetails(
            @CurrentUser UserEntity user,
            @Valid @RequestBody ProfileDetailsUpdate update
    ) {
        Optional<ProfileDetailsEntity> existing = profileDetails.findById(user.getUserId());

        ProfileDetailsEntity details;
        details = existing.orElseGet(() -> new ProfileDetailsEntity(user.getUserId()));

        details.setDisplayName(update.displayName());
        details.setCountry(update.country());
        details.setWebsite(update.website());
        details.setAbout(update.about());
        profileDetails.save(details);

        return new ProfileDetails(update.displayName(), update.country(), update.website(), update.about());
    };

    @PutMapping("/me/username")
    @Operation(
            summary = "Change the caller's username",
            description = """
                    JSON body: `username`. Same rules as the onboarding `USERNAME` step: 3-16 letters, numbers or
                    underscores, no blocked words, unique ignoring case, and not a reserved name.
                    A change of case alone of your own name (`mo` -> `Mo`) is allowed.
                    Returns the updated user.
                    """)
    @ApiResponse(responseCode = "200", description = "Username changed; body is the updated user")
    @ApiResponse(responseCode = "400", description = "Bad format, blocked word, or already your exact username (codes INVALID_USERNAME, INAPPROPRIATE_USERNAME, IDENTICAL_USERNAME, MALFORMED_BODY)")
    @ApiResponse(responseCode = "409", description = "Taken by another account, or reserved (code USERNAME_TAKEN)")
    public UserSummary updateUsername(
            @CurrentUser UserEntity user,
            @Valid @RequestBody UsernameUpdateDetails update
    ) {
        String newUsername = update.username();

        if (newUsername != null && newUsername.equals(user.getUsername())) {
            throw new AuxException(
                    HttpStatus.BAD_REQUEST,
                    "IDENTICAL_USERNAME",
                    "Username already in use",
                    "username"
            );
        }

        usernames.change(user, newUsername);
        return UserSummary.of(users.save(user));
    }

    @GetMapping("/me/last-playback")
    @Operation(
            summary = "Get the caller's last played music piece and play preferences",
            description = """
                    Everything the player needs on load. `musicPiece` is the most recent play recorded with
                    `POST /api/music-pieces/{musicPieceId}/plays`; plays of pieces made private since are skipped, and
                    it is null when the caller has never played anything they can still play. `playlistId` is null
                    when the piece wasn't played from a playlist, or the caller can no longer see that playlist;
                    `playlistOwnerUsername` and `playlistName` (for the link `/playlist/{ownerUsername}/{playlistId}`)
                    are null whenever `playlistId` is.
                    `playPreferences` is shuffle and repeat, kept across devices; the defaults (shuffle off, repeat
                    `OFF`) until `PUT /me/play-preferences` is called. Volume is not stored; it stays on the device.
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    public LastPlaybackResponse getLastPlayback(
            @CurrentUser UserEntity user
    ) {
        LastPlayback lastPlayback = playbackEventService.retrieveMostRecentPlayback(user.getUserId());
        UserPlayPreferencesEntity preferences = findPlayPreferences(user.getUserId());

        return new LastPlaybackResponse(
                lastPlayback == null ? null : lastPlayback.musicPiece(),
                lastPlayback == null ? null : lastPlayback.playlistId(),
                lastPlayback == null ? null : lastPlayback.playlistOwnerUsername(),
                lastPlayback == null ? null : lastPlayback.playlistName(),
                new PlayPreferences(preferences.isShuffleEnabled(), preferences.getRepeatPreference())
        );
    }

    @PutMapping("/me/play-preferences")
    @Operation(
            summary = "Replace the caller's play preferences",
            description = """
                    Full replace. JSON body: `shuffleEnabled`, `repeatPreference` (`PLAYLIST`, `PIECE` or `OFF`).
                    Both are required. Returns the saved preferences. Read them back with `GET /me/last-playback`.
                    """)
    @ApiResponse(responseCode = "200", description = "OK")
    @ApiResponse(responseCode = "400", description = "A field is missing or `repeatPreference` is unknown (codes INVALID_FIELD, MALFORMED_BODY)")
    public PlayPreferences updatePlayPreferences(
            @CurrentUser UserEntity user,
            @Valid @RequestBody PlayPreferences update
    ) {
        UserPlayPreferencesEntity preferences = findPlayPreferences(user.getUserId());

        preferences.setShuffleEnabled(update.shuffleEnabled());
        preferences.setRepeatPreference(update.repeatPreference());
        playPreferences.save(preferences);

        return update;
    }

    // No row until the first PUT: a new entity carries the defaults, and save() inserts it
    private UserPlayPreferencesEntity findPlayPreferences(String userId) {
        return playPreferences.findById(userId).orElseGet(() -> new UserPlayPreferencesEntity(userId));
    }

    @DeleteMapping("/me")
    @Operation(
            summary = "Delete the caller's account",
            description = """
                    JSON body: `currentPassword`. Deletes the account and everything the user had: profile, picture
                    and banner, playlists they own (as `DELETE /api/playlists/{playlistId}` does), memberships, invites
                    and notifications, saved playlists, follows both ways, favorites and play history. Their uploads
                    are deleted with their files, and leave every playlist they were in, other people's included;
                    other people's plays and favorites of them go too. Artists they created stay, but nobody can edit
                    their pfp or banner anymore. Open event streams close, and the token gets 401 from then on.
                    Rate limited like `/api/auth/**`.
                    """)
    @ApiResponse(responseCode = "204", description = "Account deleted")
    @ApiResponse(responseCode = "400", description = "Missing or bad field (code INVALID_FIELD), or unreadable body (code MALFORMED_BODY)")
    @ApiResponse(responseCode = "403", description = "Wrong current password (code WRONG_PASSWORD)")
    @ApiResponse(responseCode = "429", description = "Too many requests from this IP (code RATE_LIMITED)")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAccount(@CurrentUser UserEntity user, @Valid @RequestBody AccountDeletion request) {
        accounts.deleteAccount(user, request.currentPassword());
        // After the commit: the stream would otherwise stay open until the token expires
        liveEvents.disconnect(user.getUserId());
    }

    @GetMapping(value = "/me/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(
            summary = "Stream the caller's live updates",
            description = """
                    Server-sent events. Read it with `fetch` and the usual `Authorization: Bearer` header, never with
                    `EventSource`: it can't send headers, and the token must not go in the URL.

                    **On connect** the server sends every event below once, with the current data. **After that** it
                    sends an event again, whole, each time its data changes; replace what you have, there are no diffs.
                    Each `data` is one line of JSON: the same body the listed endpoint returns, or, for the events only
                    the stream sends, the body described below the table:

                    | `event` | `data` | Same as |
                    |---|---|---|
                    | `invites` | `PendingPlaylistInvites` | `GET /api/playlists/invites` |
                    | `recents` | `RecentListeningResponse` | stream only |
                    | `top-artists` | `TopArtistsResponse` | stream only |
                    | `library` | array of `LibraryPlaylist` | stream only |
                    | `uploads` | `UploadedMusicPiecesResponse` | `GET /api/music-pieces` |
                    | `notifications` | `NotificationPage`, first page | `GET /api/notifications` |
                    | `matches` | `MatchesResponse` | stream only |
                    | `listen-along` | `ListenAlong` | `PUT /api/users/me/listen-along` |
                    | `listeners` | `Listeners` | stream only |
                    | `friends` | `Friend`, one changed friend | a row of `GET /api/users/me/friends` |

                    - `recents`: up to 20 distinct pieces from plays recorded with
                      `POST /api/music-pieces/{musicPieceId}/plays`, most recently played first. A piece played several
                      times appears once, with the `playlistId` of its latest play and that playlist's
                      `playlistOwnerUsername` and `playlistName`, for the link `/playlist/{ownerUsername}/{playlistId}`.
                      Same rules as `GET /me/last-playback`: plays of pieces made private since are skipped, and
                      `playlistId`, `playlistOwnerUsername` and `playlistName` are null when the piece wasn't played
                      from a playlist or the caller can no longer see it. Empty when the caller has played nothing they can still play.
                    - `top-artists`: up to 20 artists ranked by how many plays the caller has recorded of their pieces,
                      all time. Ties go to the artist played most recently. Empty when the caller has played nothing.
                    - `library`: playlists the caller owns (public and private), playlists they're an accepted listener
                      or editor of (public and private), plus playlists they saved from others (public only). `isSaved`
                      is true for saved playlists. `access` is the caller's access, as on `GET /api/playlists/{username}/{playlistId}`:
                      `OWNER`, `EDITOR` or `LISTENER`, and null for a playlist they only saved. Use it to offer the
                      playlists the caller can add songs to (`OWNER` or `EDITOR`). Saved ones come first, most recently
                      saved first; the rest follow, newest created first. Sent again when the owner changes the
                      caller's permission.
                    - `matches`: up to 20 listeners who share the caller's taste, best first, for the Dashboard's
                      "People who hear it too". Leaves out the caller, users they follow, and users who haven't finished
                      onboarding. Taste comes from counted plays of public pieces (not the caller's own uploads), each
                      weighing half as much every 90 days, plus favorite artists. When anyone plays or (un)favorites an
                      artist, scores shift and the event is sent again within about a minute (batched, not per play).
                      It's sent right away after the caller follows or unfollows someone. Empty when the
                      caller has no plays or favorites. How the score works: `docs/compatibility.html`.
                    - `listen-along`: who the caller is listening along with and what they're playing (position:
                      `serverTime` minus `nowPlaying.at`). Sent whenever that changes: new piece, pause, resume, seek, or
                      them going offline (`nowPlaying` null: pause and wait). When it ends, one event with `username`
                      null and `endedReason` (`STOPPED`, `FRIEND_TURNED_OFF`, `NOT_FRIENDS` or `OFFLINE`); one that ends
                      while the caller is offline arrives in the next snapshot. Otherwise `endedReason` is null.
                    - `listeners`: who's listening along with the caller, earliest first. Empty when nobody is.
                    - `friends`: not in the snapshot. A friend whose row changed (started, paused or finished a piece,
                      a play was counted, came online or went offline, changed their listening privacy), as the caller
                      sees them. Replace that friend's row; keep the friends list's order rules.

                    **Wire format.** Each event is an `event:` line, a `data:` line, then a blank line. There is no space
                    after the colon (the SSE format allows one, so strip one if present). No `id:` or `retry:` lines.
                    A `:ping` comment line arrives every 25 seconds so proxies keep the connection open; ignore it.

                    **End of stream.** The server ends the response normally when the token expires (tokens last
                    1 hour). Reconnect with a current token, backing off on repeated failures; the first events after
                    a reconnect are a full snapshot, so nothing is missed. A 401 on reconnect means the session ended.

                    **Errors** come back as JSON before the stream starts, whatever `Accept` header was sent.
                    """)
    @ApiResponse(
            responseCode = "200",
            description = "Stream open. Stays open until the token expires or the client disconnects",
            headers = @Header(name = "X-Accel-Buffering", description = "Always `no`, so nginx-style proxies pass events through unbuffered", schema = @Schema(type = "string")),
            content = @Content(
                    mediaType = MediaType.TEXT_EVENT_STREAM_VALUE,
                    schema = @Schema(type = "string", description = "A stream of events in the wire format above"),
                    examples = @ExampleObject(name = "Snapshot, then a ping and an update", value = """
                            event:invites
                            data:{"invites":[]}

                            event:recents
                            data:{"recents":[]}

                            event:top-artists
                            data:{"artists":[]}

                            event:library
                            data:[{"playlistId":"p_8F1eB5","playlistName":"Alice's Mix","playlistCoverUrl":null,"ownerUsername":"alice","totalPieces":3,"isSaved":false}]

                            event:uploads
                            data:{"uploadedPiecesCount":0,"uploadedMusicPieces":[]}

                            event:notifications
                            data:{"notifications":[],"unreadCount":0,"nextCursor":null}

                            event:matches
                            data:{"matches":[{"user":{"userId":"u_41x9Rb","pfpUrl":null,"username":"jordan_k"},"compatibility":48,"sharedArtists":[{"artistId":"a_8f3k2Q","artistName":"Frank Ocean","artistPfpUrl":null}],"sharedTags":["r&b","chill"]}]}

                            :ping

                            event:library
                            data:[{"playlistId":"p_8F1eB5","playlistName":"Road Trip","playlistCoverUrl":null,"ownerUsername":"alice","totalPieces":3,"isSaved":false}]

                            """)))
    public SseEmitter streamEvents(
            @CurrentUser UserEntity user,
            // Already covered by the bearer security scheme; hidden so it isn't listed twice
            @Parameter(hidden = true) @RequestHeader(HttpHeaders.AUTHORIZATION) String authorization,
            HttpServletResponse response
    ) {
        // CurrentUserResolver has already checked this token, so this can't throw
        Instant expiresAt = sessions.expiresAt(authorization.substring("Bearer ".length()));
        // Stops nginx-style proxies from holding events back in a buffer
        response.setHeader("X-Accel-Buffering", "no");
        return liveEvents.connect(user.getUserId(), expiresAt);
    }

}
