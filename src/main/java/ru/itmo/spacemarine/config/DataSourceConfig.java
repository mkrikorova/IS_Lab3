package ru.itmo.spacemarine.config;

import com.alibaba.druid.pool.DruidDataSource;
import jakarta.annotation.sql.DataSourceDefinition;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.context.BeforeDestroyed;
import jakarta.enterprise.event.Observes;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.logging.Logger;

/** Payara подключает ресурс к JTA, а Druid открывает и переиспользует соединения. */
@DataSourceDefinition(
        name = "java:app/jdbc/studs",
        className = "ru.itmo.spacemarine.config.DataSourceConfig",
        minPoolSize = 0,
        maxPoolSize = 20,
        maxIdleTime = 0,
        properties = {"fish.payara.pooling=false", "fish.payara.match-connections=false"}
)
@ApplicationScoped
public class DataSourceConfig implements DataSource {

    private static final DruidDataSource POOL = createPool();

    private static DruidDataSource createPool() {
        DruidDataSource pool = new DruidDataSource();
        pool.setUrl(System.getenv("DB_URL"));
        pool.setUsername(System.getenv("DB_USER"));
        pool.setPassword(System.getenv("DB_PASSWORD"));
        pool.setInitialSize(1);
        pool.setMinIdle(1);
        pool.setMaxActive(20);
        pool.setMaxWait(5_000);
        pool.setValidationQuery("SELECT 1");
        pool.setValidationQueryTimeout(2);
        pool.setTestOnBorrow(false);
        pool.setTestWhileIdle(true);
        pool.setTimeBetweenEvictionRunsMillis(30_000);
        pool.setMinEvictableIdleTimeMillis(300_000);
        return pool;
    }

    void closePool(@Observes @BeforeDestroyed(ApplicationScoped.class) Object event) {
        POOL.close();
    }

    @Override
    public Connection getConnection() throws SQLException {
        return POOL.getConnection();
    }

    @Override
    public Connection getConnection(String user, String password) throws SQLException {
        return POOL.getConnection(user, password);
    }

    @Override
    public PrintWriter getLogWriter() {
        return POOL.getLogWriter();
    }

    @Override
    public void setLogWriter(PrintWriter writer) throws SQLException {
        POOL.setLogWriter(writer);
    }

    @Override
    public int getLoginTimeout() {
        return POOL.getLoginTimeout();
    }

    @Override
    public void setLoginTimeout(int seconds) {
        POOL.setLoginTimeout(seconds);
    }

    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        return POOL.getParentLogger();
    }

    @Override
    public <T> T unwrap(Class<T> type) throws SQLException {
        if (type.isInstance(this)) return type.cast(this);
        return POOL.unwrap(type);
    }

    @Override
    public boolean isWrapperFor(Class<?> type) {
        return type.isInstance(this) || POOL.isWrapperFor(type);
    }
}
