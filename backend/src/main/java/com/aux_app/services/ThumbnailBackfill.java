package com.aux_app.services;

import java.util.List;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import jakarta.persistence.EntityManager;

// One-off: writes the small copy of every image that was stored before thumbnails existed. Off by default. To run it,
// set AUX_IMAGES_BACKFILL_THUMBNAILS=true and restart; it works in the background, skips images that already have a
// copy (so it's safe to run again, or to stop part way), and logs how many it made. Set it back to false afterwards
@Component
public class ThumbnailBackfill implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ThumbnailBackfill.class);

    private static final List<String> URL_QUERIES = List.of(
            "select u.profilePictureUrl from UserEntity u where u.profilePictureUrl is not null",
            "select a.artistPfpUrl from ArtistEntity a where a.artistPfpUrl is not null",
            "select p.playlistCoverUrl from PlaylistEntity p where p.playlistCoverUrl is not null",
            "select m.coverUrl from MusicPieceEntity m where m.coverUrl is not null",
            "select a.coverUrl from AlbumEntity a where a.coverUrl is not null");

    private final UploadService uploads;
    private final EntityManager entityManager;
    private final boolean enabled;

    public ThumbnailBackfill(
            UploadService uploads,
            EntityManager entityManager,
            @Value("${aux.images.backfill-thumbnails:false}") boolean enabled
    ) {
        this.uploads = uploads;
        this.entityManager = entityManager;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) return;
        Set<String> urls = allImageUrls();
        log.info("Thumbnail backfill: {} images to check", urls.size());
        Thread worker = new Thread(() -> backfill(urls), "thumbnail-backfill");
        worker.setDaemon(true);
        worker.start();
    }

    Set<String> allImageUrls() {
        return URL_QUERIES.stream()
                .flatMap(query -> entityManager.createQuery(query, String.class).getResultList().stream())
                .collect(java.util.stream.Collectors.toSet());
    }

    void backfill(Set<String> urls) {
        int made = 0;
        int checked = 0;
        for (String url : urls) {
            if (uploads.ensureThumbnail(url)) made++;
            if (++checked % 100 == 0) log.info("Thumbnail backfill: {} of {} checked, {} made", checked, urls.size(), made);
        }
        log.info("Thumbnail backfill finished: {} images checked, {} thumbnails made", checked, made);
    }
}
