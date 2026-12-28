package com.myinterview.service;

import com.myinterview.repository.WorkspaceMapper;
import com.myinterview.security.SecretCryptoService;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import org.flywaydb.core.Flyway;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.util.Map;
import java.util.HashMap;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class WorkspaceDataSourceManager {
    private final WorkspaceMapper mapper;
    private final SecretCryptoService crypto;
    private final Map<String, HikariDataSource> dataSources = new ConcurrentHashMap<>();

    public WorkspaceDataSourceManager(WorkspaceMapper mapper, SecretCryptoService crypto) {
        this.mapper = mapper;
        this.crypto = crypto;
    }

    public DataSource require(String workspaceId) {
        return dataSources.computeIfAbsent(workspaceId, this::createDataSource);
    }

    public void close(String workspaceId) {
        HikariDataSource dataSource = dataSources.remove(workspaceId);
        if (dataSource != null) dataSource.close();
    }

    public Map<String, DataSource> initialized() {
        return Map.copyOf(new HashMap<String, DataSource>(dataSources));
    }

    @PreDestroy
    public void close() {
        dataSources.values().forEach(HikariDataSource::close);
        dataSources.clear();
    }

    private HikariDataSource createDataSource(String workspaceId) {
        WorkspaceMapper.DatabaseRow row = mapper.findDatabase(workspaceId);
        if (row == null || !"READY".equalsIgnoreCase(row.getStatus())) {
            throw new IllegalStateException("workspace database is not ready");
        }
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:mysql://" + row.getDatabaseHost() + ":" + row.getDatabasePort() + "/"
                + row.getDatabaseName() + "?useSSL=false&serverTimezone=UTC");
        config.setUsername(row.getDatabaseUsername());
        config.setPassword(crypto.decrypt(row.getDatabasePasswordCiphertext()));
        config.setPoolName("workspace-" + workspaceId.substring(0, Math.min(8, workspaceId.length())));
        config.setMaximumPoolSize(5);
        config.setMinimumIdle(0);
        config.setConnectionTimeout(5000);
        config.setValidationTimeout(3000);
        HikariDataSource dataSource = new HikariDataSource(config);
        try {
            Flyway.configure().dataSource(dataSource).locations("classpath:workspace-migrations")
                    .baselineOnMigrate(true).baselineVersion("1").target("2").load().migrate();
            return dataSource;
        } catch (RuntimeException | Error ex) {
            dataSource.close();
            throw ex;
        }
    }
}
