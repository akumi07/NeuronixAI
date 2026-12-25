package com.neuronix.job;

import com.neuronix.support.IntegrationTest;
import com.neuronix.support.Pdfs;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

class JobQueueTest extends IntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private TransactionTemplate transaction;
    @Autowired
    private JobPublisher publisher;
    @Autowired
    private JobStore store;
    @Autowired
    private JobWorker worker;

    @BeforeEach
    void signIn() throws Exception {
        bearer = registerAndGetBearer(uniqueEmail());
    }

    @AfterEach
    void repair() {
        embeddingModel.failing = false;
        jdbc.update("delete from jobs");
    }

    private int jobs(long documentId) {
        return jdbc.queryForObject("select count(*) from jobs where subject_id = ?", Integer.class, documentId);
    }

    private int chunks(long documentId) {
        return jdbc.queryForObject(
                "select count(*) from document_chunks where document_id = ?", Integer.class, documentId);
    }

    private long readyDocument(String text) throws Exception {
        long id = uploadPdf("a.pdf", Pdfs.withPages(text));
        awaitStatus(id, "READY");
        await().untilAsserted(() -> assertThat(jobs(id)).isZero());
        return id;
    }

    @Test
    void aJobExistsOnlyIfItsTransactionCommits() {
        transaction.executeWithoutResult(status -> {
            publisher.publish(JobType.PROCESS_DOCUMENT, -1);
            status.setRollbackOnly();
        });

        assertThat(jobs(-1)).isZero();
        assertThatThrownBy(() -> publisher.publish(JobType.PROCESS_DOCUMENT, -1))
                .isInstanceOf(IllegalTransactionStateException.class);
    }

    @Test
    void aShortOutageHealsByItself() throws Exception {
        embeddingModel.failing = true;
        long id = uploadPdf("a.pdf", Pdfs.withPages("Outage"));
        await().pollInterval(Duration.ofMillis(5)).until(() -> jdbc.queryForObject(
                "select coalesce(max(attempts), 0) from jobs where subject_id = ?", Integer.class, id) >= 1);
        embeddingModel.failing = false;

        awaitStatus(id, "READY");
        await().untilAsserted(() -> assertThat(jobs(id)).isZero());
    }

    @Test
    void aJobThatKeepsFailingIsKeptAsDead() throws Exception {
        embeddingModel.failing = true;
        long id = uploadPdf("a.pdf", Pdfs.withPages("Dead"));

        awaitStatus(id, "FAILED");
        assertThat(jdbc.queryForMap("select status, attempts, last_error from jobs where subject_id = ?", id))
                .containsEntry("status", "DEAD").containsEntry("attempts", 3)
                .containsEntry("last_error", "AiUnavailableException, caused by IllegalStateException");
    }

    /** What the database looks like when a server stopped in the middle of a job. */
    @Test
    void anotherServerTakesOverWhenTheLeaseEnds() throws Exception {
        long id = readyDocument("Crash");
        jdbc.update("update documents set status = 'PROCESSING', chunk_count = 0 where id = ?", id);
        jdbc.update("""
                insert into jobs (type, subject_id, status, attempts, lease_token, leased_until)
                values ('PROCESS_DOCUMENT', ?, 'RUNNING', 1, gen_random_uuid(), now() + interval '1 second')
                """, id);
        worker.wake();

        awaitStatus(id, "READY");
        assertThat(chunks(id)).isEqualTo(1);
    }

    @Test
    void aJobThatAlwaysStopsTheServerIsNotTriedForever() throws Exception {
        long id = readyDocument("Poison");
        jdbc.update("update documents set status = 'PROCESSING' where id = ?", id);
        jdbc.update("""
                insert into jobs (type, subject_id, status, attempts, lease_token, leased_until)
                values ('PROCESS_DOCUMENT', ?, 'RUNNING', 3, gen_random_uuid(), now() - interval '1 second')
                """, id);
        worker.wake();

        awaitStatus(id, "FAILED");
    }

    @Test
    void aSecondDeliveryChangesNothing() throws Exception {
        long id = readyDocument("Twice");
        Long chunkBefore = jdbc.queryForObject(
                "select id from document_chunks where document_id = ?", Long.class, id);

        transaction.executeWithoutResult(status -> publisher.publish(JobType.PROCESS_DOCUMENT, id));

        await().untilAsserted(() -> assertThat(jobs(id)).isZero());
        assertThat(jdbc.queryForObject("select id from document_chunks where document_id = ?", Long.class, id))
                .isEqualTo(chunkBefore);
    }

    @Test
    void aWorkerThatLostItsLeaseCannotChangeTheJob() {
        jdbc.update("insert into jobs (type, subject_id, run_at) values ('PROCESS_DOCUMENT', -7, 'epoch')");
        Job slow = store.claim(Duration.ofMillis(-1)).orElseThrow();
        Job current = store.claim(Duration.ofMinutes(1)).orElseThrow();
        assertThat(current.id()).isEqualTo(slow.id());

        store.finish(slow);
        assertThat(store.markDead(slow, "x")).isFalse();
        assertThat(jobs(-7)).isEqualTo(1);
        store.finish(current);
        assertThat(jobs(-7)).isZero();
    }

    /** The acceptance test: one user fills the whole limit. */
    @Test
    void hundredPdfsAreProcessed() throws Exception {
        long started = System.nanoTime();
        try (var pool = Executors.newFixedThreadPool(8)) {
            List<Callable<Long>> uploads = new ArrayList<>();
            for (int i = 0; i < 100; i++) {
                byte[] pdf = Pdfs.withPages("Document number " + i, "Second page");
                uploads.add(() -> uploadPdf("a.pdf", pdf));
            }
            for (var upload : pool.invokeAll(uploads)) {
                assertThat(upload.get()).isPositive();
            }
        }
        long uploaded = System.nanoTime();
        await().atMost(Duration.ofSeconds(40)).untilAsserted(() ->
                assertThat(jdbc.queryForObject("select count(*) from jobs", Integer.class)).isZero());

        System.out.printf("100 PDFs: uploaded in %d ms, processed after %d ms%n",
                (uploaded - started) / 1_000_000, (System.nanoTime() - started) / 1_000_000);
        assertThat(jdbc.queryForObject("""
                select count(*) from documents d join users u on u.id = d.user_id
                where d.status = 'READY' and d.chunk_count = 2 and d.file_name = 'a.pdf'
                  and d.user_id = (select max(user_id) from documents)
                """, Integer.class)).isEqualTo(100);
    }
}
