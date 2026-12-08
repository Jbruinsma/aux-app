package com.aux_app.dto.users;

import io.swagger.v3.oas.annotations.media.Schema;

// Strings rather than the enum, so an unknown value is a 400 INVALID_FIELD instead of MALFORMED_BODY
@Schema(description = "Who can see what the caller plays, and who can listen along with them")
public record ListeningPrivacy(
        @Schema(description = "Who can see the caller's `nowPlaying`, `lastPlayed` and `lastActiveAt`: EVERYONE, FOLLOWERS, FOLLOWING, FRIENDS or NO_ONE. Omit to keep it", example = "FRIENDS", allowableValues = {"EVERYONE", "FOLLOWERS", "FOLLOWING", "FRIENDS", "NO_ONE"})
        String listeningVisibility,
        @Schema(description = "Who can listen along with the caller, same values. Nobody outside `listeningVisibility` can, whatever this says. Omit to keep it", example = "FRIENDS", allowableValues = {"EVERYONE", "FOLLOWERS", "FOLLOWING", "FRIENDS", "NO_ONE"})
        String listenAlongAudience
) {}
