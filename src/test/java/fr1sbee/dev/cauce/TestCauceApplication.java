package fr1sbee.dev.cauce;

import org.springframework.boot.SpringApplication;

public class TestCauceApplication {

	public static void main(String[] args) {
		SpringApplication.from(CauceApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
