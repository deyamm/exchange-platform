package com.exchange.platform.analytics.service;

import java.nio.file.*;
import java.net.ServerSocket;
import java.sql.*;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import org.mybatis.spring.SqlSessionTemplate;
import com.exchange.platform.analytics.mapper.*;
import java.util.stream.Stream;
import org.apache.ibatis.session.SqlSessionFactory;
import org.flywaydb.core.api.configuration.FluentConfiguration;

/** 仅创建临时 MySQL 实例，绝不连接项目配置中的数据库。需要本机 mysqld。 */
final class AlertRuleMySqlFixture implements AutoCloseable {
    private final Path directory;
    private final Process process;
    private final String baseUrl;
    final DriverManagerDataSource dataSource;
    final JdbcTemplate jdbc;
    final AlertRuleMapper rules;
    final AlertRuleTargetMapper targets;
    final AlertRuleRuntimeMapper runtimes;
    final AlertMessageMapper messages;
    final MetricMapper metrics;

    AlertRuleMySqlFixture() throws Exception {
        directory = Files.createTempDirectory("alert-rule-mysql-");
        Path data = Files.createDirectory(directory.resolve("data"));
        Process initialize = new ProcessBuilder("mysqld", "--no-defaults", "--initialize-insecure", "--datadir=" + data,
                "--log-error=" + directory.resolve("initialize.log")).redirectErrorStream(true).redirectOutput(directory.resolve("initialize-output.log").toFile()).start();
        if (!initialize.waitFor(30, TimeUnit.SECONDS) || initialize.exitValue() != 0)
            throw new IllegalStateException("MySQL 初始化失败：" + directory.resolve("initialize.log"));
        int port;
        try (ServerSocket socket = new ServerSocket(0)) { port = socket.getLocalPort(); }
        baseUrl = "jdbc:mysql://127.0.0.1:" + port + "/";
        process = new ProcessBuilder("mysqld", "--no-defaults", "--datadir=" + data, "--port=" + port, "--bind-address=127.0.0.1",
                "--mysqlx=0", "--socket=" + directory.resolve("mysql.sock"), "--pid-file=" + directory.resolve("mysql.pid"),
                "--log-error=" + directory.resolve("server.log"), "--skip-log-bin", "--innodb-buffer-pool-size=64M")
                .redirectErrorStream(true).redirectOutput(directory.resolve("server-output.log").toFile()).start();
        boolean connected = false;
        for (int i = 0; i < 100; i++) {
            if (!process.isAlive()) break;
            try (Connection connection = DriverManager.getConnection(url(""), "root", "")) {
                connection.createStatement().execute("CREATE DATABASE alert_rule_test CHARACTER SET utf8mb4"); connected = true; break;
            } catch (SQLException ex) { Thread.sleep(100); }
        }
        if (!connected) { process.destroyForcibly(); throw new IllegalStateException("MySQL 启动失败：" + directory.resolve("server.log")); }
        dataSource = source("alert_rule_test"); jdbc = new JdbcTemplate(dataSource);
        try {
        migrate("alert_rule_test", null);
        // Seed current V2 records; historical backfill is intentionally outside this feature.
        jdbc.update("INSERT INTO app_metric (metric_code,metric_name,metric_category,target_type,unit,status) VALUES ('M','指标','FINANCE','STOCK','%',1)");
        jdbc.update("INSERT INTO alert_rule (id,rule_code,rule_name,rule_type,metric_code,condition_json,status,config_version) VALUES (1,'OLD','示例规则',1,'M',?,1,1)", AlertRuleTestFixture.rule().getConditionJson());
        jdbc.update("INSERT INTO alert_rule_target (id,rule_id,target_type,target_code) VALUES (1,1,'STOCK','A')");
        jdbc.update("INSERT INTO alert_rule_runtime (rule_id,binding_id,config_version,last_evaluated_data_time,condition_true) VALUES (1,1,1,'2026-12-01 00:00:00',1)");
        jdbc.update("INSERT INTO alert_message (rule_id,target_type,target_code,metric_code,operator,evidence_json,evaluation_key,message_title,message_content,data_time,triggered_at) VALUES (1,'STOCK','A','M','GT','{}','seed','示例消息','窗口证据','2026-12-01 00:00:00','2026-12-01 00:00:00')");
        MybatisConfiguration configuration = new MybatisConfiguration(); configuration.setMapUnderscoreToCamelCase(true);
        configuration.setDefaultEnumTypeHandler(com.baomidou.mybatisplus.core.handlers.MybatisEnumTypeHandler.class);
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor(); interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        configuration.addInterceptor(interceptor);
        MybatisSqlSessionFactoryBean bean = new MybatisSqlSessionFactoryBean(); bean.setDataSource(dataSource); bean.setConfiguration(configuration);
        SqlSessionFactory factory = bean.getObject();
        for (Class<?> mapper : new Class<?>[] { AlertRuleMapper.class, AlertRuleTargetMapper.class, AlertRuleRuntimeMapper.class, AlertMessageMapper.class, MetricMapper.class }) factory.getConfiguration().addMapper(mapper);
        SqlSessionTemplate sessions = new SqlSessionTemplate(factory);
        rules = sessions.getMapper(AlertRuleMapper.class); targets = sessions.getMapper(AlertRuleTargetMapper.class);
        runtimes = sessions.getMapper(AlertRuleRuntimeMapper.class); messages = sessions.getMapper(AlertMessageMapper.class); metrics = sessions.getMapper(MetricMapper.class);
        } catch (Exception failure) { close(); throw failure; }
    }
    DriverManagerDataSource source(String database) { return new DriverManagerDataSource(url(database), "root", ""); }
    String url(String database) { return baseUrl + database + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectTimeout=500&socketTimeout=10000"; }
    void migrate(String database, String target) {
        FluentConfiguration config = Flyway.configure().dataSource(source(database)).locations("classpath:db/migration");
        if (target != null) config.target(target);
        config.load().migrate();
    }
    @SuppressWarnings("unchecked") <T> T transactional(T object) {
        ProxyFactory proxy = new ProxyFactory(object); proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(dataSource), new AnnotationTransactionAttributeSource()));
        return (T)proxy.getProxy();
    }
    void clear() {
        for (String table : new String[] { "alert_message", "alert_rule_runtime", "alert_rule_target", "alert_rule", "app_metric" }) jdbc.update("DELETE FROM " + table);
    }
    @Override public void close() throws Exception {
        process.destroy(); if (!process.waitFor(10, TimeUnit.SECONDS)) process.destroyForcibly().waitFor();
        try (Stream<Path> files = Files.walk(directory)) { for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file); }
    }
}
