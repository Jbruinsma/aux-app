-- An album's tracklist order. Both null when unknown, and always null on a single; a piece with a track number
-- always has a disc number too (1 unless the MP3 or an editor said otherwise)
ALTER TABLE music_pieces ADD COLUMN disc_number INTEGER;
ALTER TABLE music_pieces ADD COLUMN track_number INTEGER;

-- Apple catalog lookup (AlbumCatalogService), done once per album: NULL not tried yet or it failed (tried again
-- later), 'FOUND' with its tracklist below, or 'MISSING' when Apple doesn't have the album
ALTER TABLE albums ADD COLUMN catalog_status VARCHAR CHECK (catalog_status IN ('FOUND', 'MISSING'));

CREATE TABLE album_catalog_tracks (
    album_id VARCHAR NOT NULL REFERENCES albums(album_id) ON DELETE CASCADE,
    disc_number INTEGER NOT NULL,
    track_number INTEGER NOT NULL,
    title VARCHAR NOT NULL,
    PRIMARY KEY (album_id, disc_number, track_number)
);
