package com.sharecampus.file.service;

import io.minio.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import jakarta.annotation.PostConstruct;
import java.io.InputStream;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class FileService {

    private final MinioClient minioClient;
    private final StorageQuotaService quota;
    @Value("${minio.bucket}") private String bucket;
    @Value("${minio.public-endpoint:${minio.endpoint}}") private String publicEndpoint;

    @PostConstruct
    public void init() {
        try {
            if (!minioClient.bucketExists(BucketExistsArgs.builder().bucket(bucket).build())) {
                minioClient.makeBucket(MakeBucketArgs.builder().bucket(bucket).build());
            }
        } catch (Exception e) { log.warn("MinIO未连接，文件服务降级: {}", e.getMessage()); }
    }

    public String upload(MultipartFile file) throws Exception {
        if (file.isEmpty() || file.getSize() > 10 * 1024 * 1024) throw new IllegalArgumentException("文件大小无效");
        String filename = file.getOriginalFilename() == null ? "file" : file.getOriginalFilename();
        String extension = filename.contains(".") ? filename.substring(filename.lastIndexOf('.')).toLowerCase() : "";
        if (!extension.matches("\\.[a-z0-9]{1,10}")) extension = "";
        String objectName = com.sharecampus.common.security.AccessGuard.tenantId() + "_"
                + com.sharecampus.common.security.AccessGuard.userId() + "_" + UUID.randomUUID() + extension;
        importExisting();
        quota.reserve(objectName, file.getSize());
        try (InputStream is = file.getInputStream()) {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucket).object(objectName)
                    .stream(is, file.getSize(), -1)
                    .contentType(file.getContentType()).build());
            quota.complete(objectName, file.getSize());
        } catch (Exception failure) {
            // 写入结果不明时先保留预占，补偿查询对象后确认或释放。
            log.warn("文件上传未完成，等待补偿 object={}", objectName);
            throw failure;
        }
        if (file.getContentType() != null && file.getContentType().startsWith("image/")) generateThumbnail(objectName);
        return "/api/v1/file/" + objectName;
    }

    private void generateThumbnail(String objectName) {
        try (InputStream input = minioClient.getObject(GetObjectArgs.builder().bucket(bucket).object(objectName).build())) {
            var image = javax.imageio.ImageIO.read(input);
            if (image == null) return;
            double ratio = Math.min(1.0, 200.0 / Math.max(image.getWidth(), image.getHeight()));
            var thumbnail = new java.awt.image.BufferedImage(Math.max(1, (int) (image.getWidth() * ratio)),
                    Math.max(1, (int) (image.getHeight() * ratio)), java.awt.image.BufferedImage.TYPE_INT_RGB);
            var graphics = thumbnail.createGraphics();
            try { graphics.drawImage(image, 0, 0, thumbnail.getWidth(), thumbnail.getHeight(), null); }
            finally { graphics.dispose(); }
            var output = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(thumbnail, "jpg", output);
            byte[] bytes = output.toByteArray();
            String name = objectName + "_thumb.jpg";
            quota.reserve(name, bytes.length);
            minioClient.putObject(PutObjectArgs.builder().bucket(bucket).object(name)
                    .stream(new java.io.ByteArrayInputStream(bytes), bytes.length, -1).contentType("image/jpeg").build());
            quota.complete(name, bytes.length);
        } catch (Exception failure) { log.warn("缩略图生成失败 object={}", objectName, failure); }
    }

    public InputStream download(String objectName) throws Exception {
        requireTenantObject(objectName);
        return minioClient.getObject(GetObjectArgs.builder().bucket(bucket).object(objectName).build());
    }

    /** 表单签名同时限制对象名和精确字节数，避免直传绕过额度。 */
    public java.util.Map<String, Object> uploadPolicy(String objectName, long size) throws Exception {
        requireOwner(objectName);
        importExisting();
        quota.reserve(objectName, size);
        quota.retainUntilUploadExpires(objectName);
        PostPolicy policy = new PostPolicy(bucket, java.time.ZonedDateTime.now().plusMinutes(10));
        policy.addEqualsCondition("key", objectName);
        policy.addContentLengthRangeCondition(size, size);
        var fields = new java.util.HashMap<>(minioClient.getPresignedPostFormData(policy));
        fields.put("key", objectName);
        return java.util.Map.of("url", publicEndpoint.replaceAll("/$", "") + "/" + bucket,
                "fields", fields, "objectName", objectName);
    }

    public void confirmUpload(String objectName) throws Exception {
        requireOwner(objectName);
        long size = minioClient.statObject(StatObjectArgs.builder().bucket(bucket).object(objectName).build()).size();
        quota.complete(objectName, size);
    }

    public void delete(String objectName) throws Exception {
        requireOwner(objectName);
        quota.requireDeletable(objectName);
        minioClient.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(objectName).build());
        quota.release(objectName);
        String thumbnail = objectName + "_thumb.jpg";
        minioClient.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(thumbnail).build());
        quota.release(thumbnail);
    }

    private void requireOwner(String objectName) {
        requireTenantObject(objectName);
        if (!objectName.matches("[A-Za-z0-9_.-]{1,220}")) {
            throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.PARAM_ERROR);
        }
        if (!objectName.startsWith(com.sharecampus.common.security.AccessGuard.tenantId() + "_"
                + com.sharecampus.common.security.AccessGuard.userId() + "_")) {
            throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.FORBIDDEN);
        }
    }

    private void importExisting() throws Exception {
        long tenant = com.sharecampus.common.security.AccessGuard.tenantId();
        String prefix = tenant + "_";
        quota.importExisting(() -> {
            var inventory = new java.util.HashMap<String, Long>();
            for (var result : minioClient.listObjects(ListObjectsArgs.builder().bucket(bucket).prefix(tenant == 0 ? "" : prefix).recursive(true).build())) {
                var item = result.get();
                if (item.objectName().startsWith(prefix) || tenant == 0 && item.objectName().matches("[a-f0-9-]{36}_.+")) {
                    inventory.put(item.objectName(), item.size());
                }
            }
            return inventory;
        });
    }

    public java.util.Map<String, Object> usage(long tenantId) throws Exception {
        com.sharecampus.common.security.AccessGuard.requireRole("ADMIN");
        long currentTenant = com.sharecampus.common.security.AccessGuard.tenantId();
        if (currentTenant != 0 && currentTenant != tenantId) {
            throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.FORBIDDEN);
        }
        var previous = com.sharecampus.common.security.UserContext.get();
        try {
            var context = new com.sharecampus.common.security.UserContext();
            context.setUserId(com.sharecampus.common.security.AccessGuard.userId());
            context.setTenantId(tenantId);
            context.setUserType("ADMIN");
            com.sharecampus.common.security.UserContext.set(context);
            importExisting();
            return quota.usage(tenantId);
        } finally {
            if (previous == null) com.sharecampus.common.security.UserContext.clear();
            else com.sharecampus.common.security.UserContext.set(previous);
        }
    }

    @org.springframework.scheduling.annotation.Scheduled(fixedDelayString = "${campus.storage.retry-delay-ms:60000}")
    public void reconcilePending() {
        for (var row : quota.stale()) {
            var previous = com.sharecampus.common.security.UserContext.get();
            var context = new com.sharecampus.common.security.UserContext();
            context.setTenantId(((Number) row.get("tenant_id")).longValue());
            context.setUserId(((Number) row.get("user_id")).longValue());
            String name = row.get("object_name").toString();
            try {
                com.sharecampus.common.security.UserContext.set(context);
                long size = minioClient.statObject(StatObjectArgs.builder().bucket(bucket).object(name).build()).size();
                if (size == ((Number) row.get("size_bytes")).longValue()) quota.complete(name, size);
                else {
                    minioClient.removeObject(RemoveObjectArgs.builder().bucket(bucket).object(name).build());
                    quota.release(name);
                }
            } catch (io.minio.errors.ErrorResponseException missing) {
                if ("NoSuchKey".equals(missing.errorResponse().code())) quota.release(name);
                else log.warn("文件状态查询等待重试 object={}", name, missing);
            } catch (Exception failure) {
                log.warn("文件预占等待重试 object={}", name, failure);
            } finally {
                if (previous == null) com.sharecampus.common.security.UserContext.clear();
                else com.sharecampus.common.security.UserContext.set(previous);
            }
        }
    }

    private void requireTenantObject(String objectName) {
        String prefix = com.sharecampus.common.security.AccessGuard.tenantId() + "_";
        boolean legacy = com.sharecampus.common.security.AccessGuard.tenantId() == 0 && objectName.matches("[a-f0-9-]{36}_.+");
        if ((!objectName.startsWith(prefix) && !legacy) || objectName.contains("/") || objectName.contains("\\") || objectName.contains("..")) {
            throw new com.sharecampus.common.core.exception.BizException(com.sharecampus.common.core.exception.ErrorCode.FORBIDDEN);
        }
    }

    /** 分片上传——上传分片到临时路径 */
    public String uploadChunk(String objectName, int chunkIndex, MultipartFile chunk) throws Exception {
        requireOwner(objectName);
        String chunkObject = objectName + ".part." + String.format("%04d", chunkIndex);
        try (InputStream is = chunk.getInputStream()) {
            minioClient.putObject(PutObjectArgs.builder()
                    .bucket(bucket).object(chunkObject)
                    .stream(is, chunk.getSize(), -1).build());
        }
        return chunkObject;
    }

    /** 分片上传——合并所有分片 */
    public String mergeChunks(String objectName, int totalChunks) throws Exception {
        requireOwner(objectName);
        List<ComposeSource> sources = new java.util.ArrayList<>();
        for (int i = 0; i < totalChunks; i++) {
            sources.add(ComposeSource.builder()
                    .bucket(bucket)
                    .object(objectName + ".part." + String.format("%04d", i))
                    .build());
        }
        minioClient.composeObject(ComposeObjectArgs.builder()
                .bucket(bucket).object(objectName)
                .sources(sources).build());

        // 删除临时分片
        for (int i = 0; i < totalChunks; i++) {
            minioClient.removeObject(RemoveObjectArgs.builder()
                    .bucket(bucket)
                    .object(objectName + ".part." + String.format("%04d", i))
                    .build());
        }
        return "/api/v1/file/" + objectName;
    }
}
