-- Who can see what a user plays (nowPlaying, lastPlayed), and who can listen along with them. Listening along also
-- needs listening_visibility to include the listener; ListeningAudience.includes decides both
ALTER TABLE users ADD COLUMN listening_visibility VARCHAR NOT NULL DEFAULT 'FRIENDS'
    CHECK (listening_visibility IN ('EVERYONE', 'FOLLOWERS', 'FOLLOWING', 'FRIENDS', 'NO_ONE'));
ALTER TABLE users ADD COLUMN listen_along_audience VARCHAR NOT NULL DEFAULT 'FRIENDS'
    CHECK (listen_along_audience IN ('EVERYONE', 'FOLLOWERS', 'FOLLOWING', 'FRIENDS', 'NO_ONE'));
