package ru.itmo.spacemarine.storage;

import jakarta.annotation.PreDestroy;
import jakarta.enterprise.context.ApplicationScoped;
import ru.itmo.spacemarine.service.exception.ImportException;
import ru.itmo.spacemarine.service.exception.NotFoundException;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

@ApplicationScoped
public class ImportObjectStore {

    private static final Logger LOG = Logger.getLogger(ImportObjectStore.class.getName());
    private final String bucket = System.getenv().getOrDefault("S3_BUCKET", "spacemarine-imports");
    private S3Client client;

    public void put(String key, byte[] content) {
        try {
            client().putObject(r -> r.bucket(bucket).key(key).contentType("application/json"),
                    RequestBody.fromBytes(content));
        } catch (SdkException e) {
            throw unavailable(e);
        }
    }

    public byte[] download(String key) {
        try {
            return client().getObjectAsBytes(r -> r.bucket(bucket).key(key)).asByteArray();
        } catch (NoSuchKeyException e) {
            throw new NotFoundException("Файл импорта не найден");
        } catch (SdkException e) {
            throw unavailable(e);
        }
    }

    public void delete(String key) {
        try {
            client().deleteObject(r -> r.bucket(bucket).key(key));
        } catch (SdkException e) {
            throw unavailable(e);
        }
    }

    private synchronized S3Client client() {
        if (client == null) {
            client = S3Client.builder()
                    .endpointOverride(URI.create(required("S3_ENDPOINT")))
                    .region(Region.US_EAST_1)
                    .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(
                            required("S3_ACCESS_KEY"), required("S3_SECRET_KEY"))))
                    .forcePathStyle(true)
                    .requestChecksumCalculation(software.amazon.awssdk.core.checksums.RequestChecksumCalculation.WHEN_REQUIRED)
                    .responseChecksumValidation(software.amazon.awssdk.core.checksums.ResponseChecksumValidation.WHEN_REQUIRED)
                    .overrideConfiguration(c -> c.apiCallTimeout(Duration.ofSeconds(15))
                            .apiCallAttemptTimeout(Duration.ofSeconds(5)))
                    .build();
        }
        return client;
    }

    private static String required(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new ImportException(503, "Не задан параметр хранилища " + name, List.of());
        }
        return value;
    }

    private static ImportException unavailable(SdkException e) {
        LOG.log(Level.WARNING, "Ошибка запроса к S3", e);
        return new ImportException(503, "Хранилище файлов недоступно", List.of());
    }

    @PreDestroy
    synchronized void close() {
        if (client != null) client.close();
    }
}
