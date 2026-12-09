package com.sharecampus.file.service;

import com.sharecampus.common.core.exception.BizException;
import com.sharecampus.common.core.model.Result;
import com.sharecampus.common.security.UserContext;
import com.sharecampus.file.feign.StoragePolicyClient;
import io.minio.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.*;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringJUnitConfig(StorageIntegrationTest.Config.class)
class StorageIntegrationTest {
    private static final String BUCKET = "campus-next-storage-test";
    private static final boolean LIVE = System.getProperty("campus.test.minio.endpoint") != null;

    @Configuration
    @EnableTransactionManagement
    @Import({StorageQuotaService.class, FileService.class})
    static class Config {
        @Bean DataSource dataSource() {
            String mysql = System.getProperty("campus.test.mysql.base-url");
            if (mysql != null) return new DriverManagerDataSource(mysql + "/campus_flow_test_file?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai", "root", System.getenv("CAMPUS_TEST_MYSQL_PASSWORD"));
            return new DriverManagerDataSource("jdbc:h2:mem:storage;MODE=MySQL;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000", "sa", "");
        }
        @Bean JdbcTemplate jdbc(DataSource source) { return new JdbcTemplate(source); }
        @Bean PlatformTransactionManager transactions(DataSource source) { return new DataSourceTransactionManager(source); }
        @Bean StoragePolicyClient policy() { return mock(StoragePolicyClient.class); }
        @Bean MinioClient minio() {
            if (LIVE) return MinioClient.builder().endpoint(System.getProperty("campus.test.minio.endpoint"))
                    .credentials("campusnext", System.getenv("CAMPUS_TEST_MINIO_PASSWORD")).build();
            return mock(MinioClient.class);
        }
        @Bean static org.springframework.context.support.PropertySourcesPlaceholderConfigurer properties() {
            var config = new org.springframework.context.support.PropertySourcesPlaceholderConfigurer();
            var properties = new Properties();
            properties.put("minio.bucket", BUCKET);
            properties.put("minio.endpoint", System.getProperty("campus.test.minio.endpoint", "http://127.0.0.1:19000"));
            config.setProperties(properties);
            return config;
        }
    }

    @Autowired StorageQuotaService quota;
    @Autowired FileService files;
    @Autowired JdbcTemplate jdbc;
    @Autowired StoragePolicyClient policy;
    @Autowired MinioClient minio;

    private static void identity(long tenant) {
        UserContext context = new UserContext();
        context.setUserId(7L);
        context.setTenantId(tenant);
        context.setUserType("STUDENT");
        UserContext.set(context);
    }

    private static void identityAdmin(long tenant) {
        identity(tenant);
        UserContext.get().setUserType("ADMIN");
    }

    @BeforeEach void prepare() throws Exception {
        identity(3L);
        jdbc.execute("DROP TABLE IF EXISTS stored_object");
        jdbc.execute("DROP TABLE IF EXISTS storage_guard");
        jdbc.execute("CREATE TABLE storage_guard (tenant_id BIGINT PRIMARY KEY,inventory_ready TINYINT DEFAULT 0)");
        jdbc.execute("CREATE TABLE stored_object (object_name VARCHAR(255) PRIMARY KEY,tenant_id BIGINT,user_id BIGINT,size_bytes BIGINT,status VARCHAR(20),delete_after DATETIME,created_at DATETIME DEFAULT CURRENT_TIMESTAMP)");
        reset(policy);
        when(policy.active()).thenReturn(Result.success(Map.of("maxStorageMb", 1)));
        if (LIVE) {
            for (var result : minio.listObjects(ListObjectsArgs.builder().bucket(BUCKET).recursive(true).build())) {
                minio.removeObject(RemoveObjectArgs.builder().bucket(BUCKET).object(result.get().objectName()).build());
            }
        } else {
            reset(minio);
            when(minio.listObjects(any(ListObjectsArgs.class))).thenReturn(List.of());
            when(minio.getPresignedPostFormData(any(PostPolicy.class))).thenReturn(Map.of("policy", "fixture"));
        }
    }

    @AfterEach void cleanup() { UserContext.clear(); }

    @Test void reservationsConsumeQuotaAndCompletionIsIdempotent() {
        quota.reserve("3_7_one.txt", 600_000);
        assertThrows(BizException.class, () -> quota.reserve("3_7_two.txt", 600_000));
        quota.complete("3_7_one.txt", 600_000);
        quota.complete("3_7_one.txt", 600_000);
        assertEquals(600_000L, quota.usage().get("usedBytes"));
        assertEquals(0L, quota.usage().get("reservedBytes"));
        quota.release("3_7_one.txt");
        quota.release("3_7_one.txt");
        assertEquals(0L, quota.usage().get("usedBytes"));
    }

    @Test void simultaneousReservationsCannotExceedPlan() throws Exception {
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            List<Future<Boolean>> requests = new ArrayList<>();
            for (int index = 0; index < 2; index++) {
                String name = "3_7_concurrent-" + index;
                requests.add(executor.submit(() -> {
                    identity(3L);
                    try { start.await(); quota.reserve(name, 600_000); return true; }
                    catch (BizException expected) { return false; }
                    finally { UserContext.clear(); }
                }));
            }
            start.countDown();
            assertNotEquals(requests.get(0).get(15, TimeUnit.SECONDS), requests.get(1).get(15, TimeUnit.SECONDS));
            assertEquals(600_000L, quota.usage().get("reservedBytes"));
        } finally { executor.shutdownNow(); }
    }

    @Test void tenantAndObjectOwnershipAreEnforced() {
        quota.reserve("3_7_private.txt", 10);
        identity(4L);
        assertEquals(0L, quota.usage().get("objectCount"));
        assertThrows(BizException.class, () -> files.download("3_7_private.txt"));
        assertThrows(BizException.class, () -> files.uploadPolicy("4_8_private.txt", 10));
        assertThrows(BizException.class, () -> files.delete("3_7_private.txt"));
    }

    @Test void platformCanQuerySchoolUsageButSchoolAdminsCannotCrossTenants() throws Exception {
        quota.reserve("3_7_usage.txt", 25);
        identityAdmin(0L);
        assertEquals(25L, files.usage(3L).get("reservedBytes"));
        identityAdmin(4L);
        assertThrows(BizException.class, () -> files.usage(3L));
        identity(0L);
        assertThrows(BizException.class, () -> files.usage(3L));
    }

    @Test void uploadPersistsObjectAndAllowsDownloadAndDelete() throws Exception {
        byte[] content = "storage integration".getBytes(StandardCharsets.UTF_8);
        String path = files.upload(new MockMultipartFile("file", "proof.txt", "text/plain", content));
        String name = path.substring(path.lastIndexOf('/') + 1);
        identityAdmin(3L);
        assertEquals((long) content.length, files.usage(3L).get("usedBytes"));
        if (LIVE) try (var input = files.download(name)) { assertArrayEquals(content, input.readAllBytes()); }
        files.delete(name);
        assertEquals(0L, quota.usage().get("objectCount"));
    }

    @Test void signedFormRestrictsSizeAndConfirmsUploadedBytes() throws Exception {
        String name = "3_7_signed.txt";
        byte[] content = "signed form".getBytes(StandardCharsets.UTF_8);
        var ticket = files.uploadPolicy(name, content.length);
        assertEquals((long) content.length, quota.usage().get("reservedBytes"));
        assertThrows(BizException.class, () -> files.uploadPolicy(name, content.length));
        if (LIVE) {
            assertEquals(204, postForm(ticket, content).statusCode());
            files.confirmUpload(name);
            assertEquals((long) content.length, quota.usage().get("usedBytes"));
            assertTrue(postForm(ticket, new byte[content.length + 1]).statusCode() >= 400);
        } else {
            quota.complete(name, content.length);
        }
        assertThrows(BizException.class, () -> files.delete(name));
        jdbc.update("UPDATE stored_object SET delete_after=?", LocalDateTime.now().minusMinutes(1));
        files.delete(name);
        assertEquals(0L, quota.usage().get("objectCount"));
    }

    @Test void uncertainUploadRemainsReservedUntilRecoveryChecksObject() throws Exception {
        String name = "3_7_recover.txt";
        quota.reserve(name, 6);
        if (LIVE) {
            minio.putObject(PutObjectArgs.builder().bucket(BUCKET).object(name)
                    .stream(new java.io.ByteArrayInputStream(new byte[6]), 6, -1).build());
        } else {
            StatObjectResponse response = mock(StatObjectResponse.class);
            when(response.size()).thenReturn(6L);
            when(minio.statObject(any(StatObjectArgs.class))).thenReturn(response);
        }
        jdbc.update("UPDATE stored_object SET created_at=?", LocalDateTime.now().minusMinutes(30));
        files.reconcilePending();
        assertEquals(6L, quota.usage().get("usedBytes"));
        assertEquals(3L, UserContext.currentTenantId());
    }

    @Test void previouslyUploadedObjectsCountTowardsQuota() throws Exception {
        if (LIVE) {
            minio.putObject(PutObjectArgs.builder().bucket(BUCKET).object("3_7_legacy.txt")
                    .stream(new java.io.ByteArrayInputStream(new byte[800_000]), 800_000, -1).build());
        } else {
            var item = mock(io.minio.messages.Item.class);
            when(item.objectName()).thenReturn("3_7_legacy.txt");
            when(item.size()).thenReturn(800_000L);
            when(minio.listObjects(any(ListObjectsArgs.class))).thenReturn(List.of(new io.minio.Result<>(item)));
        }
        identityAdmin(3L);
        assertEquals(800_000L, files.usage(3L).get("usedBytes"));
        assertThrows(BizException.class, () -> files.upload(new MockMultipartFile("file", "large.txt", "text/plain", new byte[400_000])));
    }

    @Test void imageThumbnailIsStoredAndCountedAndDeletedWithOriginal() throws Exception {
        var buffer = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(400, 400, java.awt.image.BufferedImage.TYPE_INT_RGB), "png", buffer);
        String path = files.upload(new MockMultipartFile("file", "proof.png", "image/png", buffer.toByteArray()));
        String name = path.substring(path.lastIndexOf('/') + 1);
        if (LIVE) {
            try (var stream = files.download(name + "_thumb.jpg")) {
                var thumbnail = javax.imageio.ImageIO.read(stream);
                assertEquals(200, thumbnail.getWidth());
                assertEquals(200, thumbnail.getHeight());
            }
            assertEquals(2L, quota.usage().get("objectCount"));
            assertTrue((long) quota.usage().get("usedBytes") > buffer.size());
        }
        files.delete(name);
        assertEquals(0L, quota.usage().get("objectCount"));
    }

    @Test void httpUploadDownloadAndTenantDenialUseNormalControllerRoutes() throws Exception {
        String key = "file-http-test-key";
        var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders
                .standaloneSetup(new com.sharecampus.file.controller.FileController(files))
                .setControllerAdvice(new com.sharecampus.common.core.exception.GlobalExceptionHandler())
                .addFilters(new com.sharecampus.common.security.UserContextFilter(key),
                        new com.sharecampus.common.security.GatewayAuthFilter(key)).build();
        var upload = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/v1/file/upload")
                .file(new MockMultipartFile("file", "http.txt", "text/plain", new byte[]{1,2,3}))
                .header("X-Gateway-Key", key).header("X-User-Id", "7").header("X-Tenant-Id", "3").header("X-User-Type", "STUDENT"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk()).andReturn();
        String path = com.fasterxml.jackson.databind.json.JsonMapper.builder().build().readTree(upload.getResponse().getContentAsString()).get("data").asText();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path)
                .header("X-Gateway-Key", key).header("X-User-Id", "7").header("X-Tenant-Id", "4").header("X-User-Type", "STUDENT"))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.code").value(403));
        if (LIVE) {
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(path)
                    .header("X-Gateway-Key", key).header("X-User-Id", "7").header("X-Tenant-Id", "3").header("X-User-Type", "STUDENT"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().bytes(new byte[]{1,2,3}));
        }
        assertNull(UserContext.get());
    }

    @Test void expiredReservationWithoutObjectIsReleasedAfterCheckingStorage() throws Exception {
        quota.reserve("3_7_missing.txt", 20);
        jdbc.update("UPDATE stored_object SET created_at=?", LocalDateTime.now().minusMinutes(30));
        if (!LIVE) {
            var error = new io.minio.messages.ErrorResponse("NoSuchKey", "missing", BUCKET, "3_7_missing.txt", null, null, null);
            when(minio.statObject(any(StatObjectArgs.class))).thenThrow(new io.minio.errors.ErrorResponseException(error, null, "missing"));
        }
        files.reconcilePending();
        assertEquals(0L, quota.usage().get("reservedBytes"));
        assertEquals(0L, quota.usage().get("objectCount"));
    }

    @SuppressWarnings("unchecked")
    private java.net.http.HttpResponse<String> postForm(Map<String, Object> ticket, byte[] bytes) throws Exception {
        String boundary = "campus-test-" + UUID.randomUUID();
        var body = new java.io.ByteArrayOutputStream();
        for (var entry : ((Map<String, String>) ticket.get("fields")).entrySet()) {
            body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"" + entry.getKey() + "\"\r\n\r\n" + entry.getValue() + "\r\n").getBytes(StandardCharsets.UTF_8));
        }
        body.write(("--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"proof.txt\"\r\nContent-Type: text/plain\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.write(bytes);
        body.write(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        var request = java.net.http.HttpRequest.newBuilder(java.net.URI.create(ticket.get("url").toString()))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .POST(java.net.http.HttpRequest.BodyPublishers.ofByteArray(body.toByteArray())).build();
        return java.net.http.HttpClient.newHttpClient().send(request, java.net.http.HttpResponse.BodyHandlers.ofString());
    }
}
