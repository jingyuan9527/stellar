package com.stellar;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
@MapperScan({"com.stellar.ai.mapper", "com.stellar.tts.mapper", "com.stellar.game.mapper", "com.stellar.system.mapper", "com.stellar.memos.mapper", "com.stellar.shop.mapper", "com.stellar.bookmark.mapper", "com.stellar.scheduler.mapper", "com.stellar.weekly.mapper", "com.stellar.inbox.mapper"})
public class StellarApplication {

    public static void main(String[] args) {
        SpringApplication.run(StellarApplication.class, args);
    }
}
