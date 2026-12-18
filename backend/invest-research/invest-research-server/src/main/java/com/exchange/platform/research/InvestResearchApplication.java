package com.exchange.platform.research;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@MapperScan("com.exchange.platform.research.mapper")
@EnableCaching
@EnableScheduling
public class InvestResearchApplication {
    public static void main(String[] args) {
        SpringApplication.run(InvestResearchApplication.class, args);
    }
}
