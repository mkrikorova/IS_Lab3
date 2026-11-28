package ru.itmo.spacemarine.config;

import jakarta.annotation.sql.DataSourceDefinition;
import jakarta.enterprise.context.ApplicationScoped;

/** Druid управляет физическими соединениями, Payara подключает ресурс к JTA. */
@DataSourceDefinition(
        name = "java:app/jdbc/studs",
        className = "com.alibaba.druid.pool.DruidDataSource",
        url = "${ENV=DB_URL}",
        user = "${ENV=DB_USER}",
        password = "${ENV=DB_PASSWORD}",
        properties = {
                "fish.payara.pooling=false",
                "initialSize=1",
                "minIdle=1",
                "maxActive=20",
                "maxWait=5000",
                "validationQuery=SELECT 1",
                "validationQueryTimeout=2",
                "testOnBorrow=false",
                "testWhileIdle=true",
                "timeBetweenEvictionRunsMillis=30000",
                "minEvictableIdleTimeMillis=300000"
        }
)
@ApplicationScoped
public class DataSourceConfig {
}
