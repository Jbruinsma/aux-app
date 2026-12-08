package com.aux_app.dto.users;

import io.swagger.v3.oas.annotations.media.Schema;

// Stored in users.listening_visibility and users.listen_along_audience
@Schema(description = "Who a listening setting covers. EVERYONE; FOLLOWERS, people who follow the user; FOLLOWING, people the user follows, even if they don't follow back; FRIENDS (default), people who follow each other with the user; NO_ONE")
public enum ListeningAudience {
    EVERYONE,
    FOLLOWERS,
    FOLLOWING,
    FRIENDS,
    NO_ONE;

    // Whether a viewer other than the owner is covered. A signed-out viewer follows no one and nobody follows them
    public boolean includes(boolean viewerFollowsOwner, boolean ownerFollowsViewer) {
        return switch (this) {
            case EVERYONE -> true;
            case FOLLOWERS -> viewerFollowsOwner;
            case FOLLOWING -> ownerFollowsViewer;
            case FRIENDS -> viewerFollowsOwner && ownerFollowsViewer;
            case NO_ONE -> false;
        };
    }

    // Null for anything else, so the caller can answer 400
    public static ListeningAudience parse(String value) {
        for (ListeningAudience audience : values()) {
            if (audience.name().equals(value)) return audience;
        }
        return null;
    }
}
