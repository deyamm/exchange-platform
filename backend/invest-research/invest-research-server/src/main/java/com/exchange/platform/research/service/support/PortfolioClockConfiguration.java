package com.exchange.platform.research.service.support;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 生产提交时间仅来自服务器Clock；客户端不能回填，测试可显式替换时钟。 */
@Configuration(proxyBeanMethods = false)
public class PortfolioClockConfiguration {
    @Bean
    public Clock portfolioClock() {
        return Clock.systemUTC();
    }
}
