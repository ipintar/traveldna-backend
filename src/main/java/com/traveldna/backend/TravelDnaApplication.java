package com.traveldna.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@ConfigurationPropertiesScan
@SpringBootApplication
public class TravelDnaApplication {

	public static void main(String[] args) {
		SpringApplication.run(TravelDnaApplication.class, args);
	}

}
