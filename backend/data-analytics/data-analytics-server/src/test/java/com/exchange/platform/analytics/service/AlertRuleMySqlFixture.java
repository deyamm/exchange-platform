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
        try (var socket = new ServerSocket(0)) { port = socket.getLocalPort(); }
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
        migrate("alert_rule_test", "5");
        // 模拟建设期旧单标的定义、水位、消息；升级后保持可映射样本。
        jdbc.update("INSERT INTO app_metric (metric_code,metric_name,metric_category,target_type,unit,status) VALUES ('M','指标','FINANCE','STOCK','%',1)");
        jdbc.update("INSERT INTO alert_rule (id,rule_code,rule_name,rule_type,target_type,target_code,metric_code,condition_json,status,effective_end_time) VALUES (1,'OLD','旧规则',1,'STOCK','A','M','{\"operator\":\"GT\",\"threshold\":10}',1,'2000-01-01')");
        jdbc.update("INSERT INTO alert_rule_runtime (rule_id,last_evaluated_data_time,condition_true) VALUES (1,'2026-12-01 15:00:00',1)");
        jdbc.update("INSERT INTO alert_message (rule_id,target_type,target_code,metric_code,operator,threshold,trigger_value,message_title,message_content,data_time,triggered_at) VALUES (1,'STOCK','A','M','GT',10,20,'旧消息','历史内容','2026-12-01 15:00:00','2026-12-01 15:00:00')");
        migrate("alert_rule_test", null);
        var configuration = new MybatisConfiguration(); configuration.setMapUnderscoreToCamelCase(true);
        configuration.setDefaultEnumTypeHandler(com.baomidou.mybatisplus.core.handlers.MybatisEnumTypeHandler.class);
        var interceptor = new MybatisPlusInterceptor(); interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));
        configuration.addInterceptor(interceptor);
        var bean = new MybatisSqlSessionFactoryBean(); bean.setDataSource(dataSource); bean.setConfiguration(configuration);
        var factory = bean.getObject();
        for (Class<?> mapper : new Class<?>[] { AlertRuleMapper.class, AlertRuleTargetMapper.class, AlertRuleRuntimeMapper.class, AlertMessageMapper.class, MetricMapper.class }) factory.getConfiguration().addMapper(mapper);
        var sessions = new SqlSessionTemplate(factory);
        rules = sessions.getMapper(AlertRuleMapper.class); targets = sessions.getMapper(AlertRuleTargetMapper.class);
        runtimes = sessions.getMapper(AlertRuleRuntimeMapper.class); messages = sessions.getMapper(AlertMessageMapper.class); metrics = sessions.getMapper(MetricMapper.class);
        } catch (Exception failure) { close(); throw failure; }
    }
    DriverManagerDataSource source(String database) { return new DriverManagerDataSource(url(database), "root", ""); }
    String url(String database) { return baseUrl + database + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectTimeout=500&socketTimeout=10000"; }
    void migrate(String database, String target) {
        var config = Flyway.configure().dataSource(source(database)).locations("classpath:db/migration");
        if (target != null) config.target(target);
        config.load().migrate();
    }
    @SuppressWarnings("unchecked") <T> T transactional(T object) {
        var proxy = new ProxyFactory(object); proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(new DataSourceTransactionManager(dataSource), new AnnotationTransactionAttributeSource()));
        return (T)proxy.getProxy();
    }
    void clear() {
        for (String table : new String[] { "alert_message", "alert_rule_runtime", "alert_rule_target", "alert_rule", "app_metric" }) jdbc.update("DELETE FROM " + table);
    }
    @Override public void close() throws Exception {
        process.destroy(); if (!process.waitFor(10, TimeUnit.SECONDS)) process.destroyForcibly().waitFor();
        try (var files = Files.walk(directory)) { for (Path file : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file); }
    }
}
