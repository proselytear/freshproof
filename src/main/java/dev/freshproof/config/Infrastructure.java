package dev.freshproof.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.jdbc.DataSourceProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.*;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.kafka.config.TopicBuilder;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.transaction.support.TransactionTemplate;
import javax.sql.DataSource;
import java.time.Clock;
import dev.freshproof.demo.LabClock;

@Configuration
public class Infrastructure {
    @Bean @Primary @ConfigurationProperties("spring.datasource")
    DataSourceProperties databaseProperties() { return new DataSourceProperties(); }
    private HikariDataSource pool(DataSourceProperties p, String name, int size) {
        HikariDataSource ds = p.initializeDataSourceBuilder().type(HikariDataSource.class).build();
        ds.setPoolName(name); ds.setMaximumPoolSize(size); ds.setConnectionTimeout(250);
        return ds;
    }
    @Bean @Primary DataSource dataSource(DataSourceProperties p) { return pool(p, "canon-commands", 8); }
    @Bean DataSource projectionDataSource(DataSourceProperties p) { return pool(p, "projection", 8); }
    @Bean DataSource fallbackDataSource(DataSourceProperties p) { return pool(p, "canon-fallback", 24); }
    @Bean @Primary JdbcTemplate jdbcTemplate(@Qualifier("dataSource") DataSource ds) { return new JdbcTemplate(ds); }
    @Bean JdbcTemplate projectionJdbc(@Qualifier("projectionDataSource") DataSource ds) { return new JdbcTemplate(ds); }
    @Bean JdbcTemplate fallbackJdbc(@Qualifier("fallbackDataSource") DataSource ds) { return new JdbcTemplate(ds); }
    @Bean DataSourceTransactionManager transactionManager(@Qualifier("dataSource") DataSource ds) { return new DataSourceTransactionManager(ds); }
    @Bean TransactionTemplate canonTx(DataSourceTransactionManager tm) { return new TransactionTemplate(tm); }
    @Bean Clock clock(Environment env) {
        return env.matchesProfiles("demo", "test") ? new LabClock() : Clock.systemUTC();
    }
    @Bean NewTopic personsTopic() { return TopicBuilder.name("freshproof.persons").partitions(1).replicas(1).build(); }
    @Bean NewTopic deadLetterTopic() { return TopicBuilder.name("freshproof.persons.DLT").partitions(1).replicas(1).build(); }
    @Bean org.springframework.kafka.listener.DefaultErrorHandler kafkaErrors() {
        return new org.springframework.kafka.listener.DefaultErrorHandler(new org.springframework.util.backoff.FixedBackOff(100,org.springframework.util.backoff.FixedBackOff.UNLIMITED_ATTEMPTS));
    }
}
