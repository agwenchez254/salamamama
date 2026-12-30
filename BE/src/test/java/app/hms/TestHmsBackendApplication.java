package app.hms;

import org.springframework.boot.SpringApplication;

public class TestHmsBackendApplication {

	public static void main(String[] args) {
		SpringApplication.from(HmsBackendApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
