package com.myinterview.integration;

import com.aliyun.oss.OSS;
import com.aliyun.oss.OSSClientBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.InputStream;

/** Optional OSS adapter. It never silently pretends an upload succeeded. */
@Service
public class OssStorageService {
    private final String endpoint;
    private final String accessKey;
    private final String secret;
    private final String bucket;
    public OssStorageService(@Value("${app.oss.endpoint:}") String endpoint,
                             @Value("${app.oss.access-key:}") String accessKey,
                             @Value("${app.oss.secret-key:}") String secret,
                             @Value("${app.oss.bucket:}") String bucket) {
        this.endpoint = endpoint; this.accessKey = accessKey; this.secret = secret; this.bucket = bucket;
    }
    public boolean configured() { return !endpoint.isBlank() && !accessKey.isBlank() && !secret.isBlank() && !bucket.isBlank(); }
    public String put(String objectKey, InputStream content, long length, String contentType) {
        if (!configured()) throw new IllegalStateException("OSS is not configured; set APP_OSS_ENDPOINT, APP_OSS_ACCESS_KEY, APP_OSS_SECRET_KEY and APP_OSS_BUCKET");
        OSS client = new OSSClientBuilder().build(endpoint, accessKey, secret);
        try { client.putObject(bucket, objectKey, content); return objectKey; }
        finally { client.shutdown(); }
    }
    public void delete(String objectKey) {
        if (!configured()) throw new IllegalStateException("OSS is not configured");
        OSS client = new OSSClientBuilder().build(endpoint, accessKey, secret);
        try { client.deleteObject(bucket, objectKey); } finally { client.shutdown(); }
    }
}
