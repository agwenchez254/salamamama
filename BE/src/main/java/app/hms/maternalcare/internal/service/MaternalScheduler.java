package app.hms.maternalcare.internal.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Background sweeps. Multi-node deployments should front these with ShedLock (TODO) to avoid duplicate runs; the escalation idempotency keys already make duplicates harmless. */
@Component
class MaternalScheduler {
    private final PostpartumService postpartum;
    private final EpisodeService episodes;

    MaternalScheduler(PostpartumService postpartum, EpisodeService episodes) { this.postpartum = postpartum; this.episodes = episodes; }

    @Scheduled(cron = "${hms.maternal.overdue-scan-cron}")
    void scan() {
        postpartum.scanOverdue(Instant.now());
        episodes.markMissedAnc(LocalDate.now(ZoneOffset.UTC));
    }
}
