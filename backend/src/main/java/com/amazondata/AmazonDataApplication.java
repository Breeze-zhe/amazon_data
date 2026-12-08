package com.amazondata;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
@MapperScan("com.amazondata.**.mapper")
public class AmazonDataApplication {

    public static void main(String[] args) {
        SpringApplication.run(AmazonDataApplication.class, args);
    }
}
