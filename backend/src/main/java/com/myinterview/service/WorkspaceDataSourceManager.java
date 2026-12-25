package com.myinterview.service;

import com.myinterview.repository.WorkspaceMapper;
import com.myinterview.security.SecretCryptoService;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.util.Map;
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
        return new HikariDataSource(config);
    }
}
