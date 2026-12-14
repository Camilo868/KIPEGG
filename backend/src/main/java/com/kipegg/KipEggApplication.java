package com.kipegg;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class KipEggApplication {
  public static void main(String[] args) {
    SpringApplication.run(KipEggApplication.class, args);
  }
}
