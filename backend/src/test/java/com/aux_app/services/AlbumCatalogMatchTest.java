package com.aux_app.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.aux_app.services.AlbumCatalogService.Item;
import com.aux_app.services.AlbumCatalogService.Track;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

// AlbumCatalogService's matching, ported from the frontend's albumOrder.js
class AlbumCatalogMatchTest {

    @Test
    void titleKeysDropCreditsAndReleaseNotes() {
        assertEquals("moneytrees", AlbumCatalogService.titleKey("Money Trees (feat. Jay Rock)"));
        assertEquals("swimmingpoolsdrank", AlbumCatalogService.titleKey("Swimming Pools (Drank) [Extended Version]"));
        assertEquals("bitchdontkillmyviberemix", AlbumCatalogService.titleKey("Bitch, Don’t Kill My Vibe (feat. JAY-Z) [Remix]"));
        assertEquals("swimmingpools", AlbumCatalogService.baseTitleKey("Swimming Pools (Drank) [Extended Version]"));
        assertEquals("beyonceandme", AlbumCatalogService.titleKey("Beyoncé & Me"));
    }

    @Test
    void exactTitlesWinThenBareOnesAndEachTrackIsUsedOnce() {
        List<Track> tracks = List.of(new Track(1, 1, "Bitch, Don't Kill My Vibe"),
                new Track(1, 2, "Swimming Pools (Drank) [Extended Version]"),
                new Track(2, 1, "Bitch, Don't Kill My Vibe (Remix)"));
        Map<Integer, Track> matches = AlbumCatalogService.matchTracks(List.of(
                "Bitch, Don’t Kill My Vibe (Remix)", "Swimming Pools", "Bitch, Don’t Kill My Vibe", "Not On It"), tracks);
        assertEquals(tracks.get(2), matches.get(0));
        assertEquals(tracks.get(1), matches.get(1));
        assertEquals(tracks.get(0), matches.get(2));
        assertNull(matches.get(3));
    }

    @Test
    void pickAlbumPrefersTheSameEditionAndTheOriginal() {
        Item standard = album("good kid, m.A.A.d city", "explicit", 12);
        Item deluxe = album("good kid, m.A.A.d city (Deluxe Version)", "explicit", 13);
        Item clean = album("good kid, m.A.A.d city", "cleaned", 12);
        Item otherArtist = new Item("collection", null, 1L, "Someone Else", 9L, "good kid, m.A.A.d city", "explicit", 30, null, null, null);
        List<Item> results = List.of(clean, deluxe, standard, otherArtist);
        assertEquals(standard, AlbumCatalogService.pickAlbum(results, "Kendrick Lamar", "good kid, m.A.A.d city"));
        assertEquals(deluxe, AlbumCatalogService.pickAlbum(results, "Kendrick Lamar", "good kid, m.A.A.d city (Deluxe)"));
        assertNull(AlbumCatalogService.pickAlbum(results, "Kendrick Lamar", "DAMN."));
    }

    private static Item album(String name, String explicitness, int tracks) {
        return new Item("collection", null, 1L, "Kendrick Lamar", (long) name.hashCode(), name, explicitness, tracks, null, null, null);
    }
}
