package com.hackathon.copayagent;

import com.hackathon.copayagent.config.SSLTrustManager;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class CopayagentApplication {

	public static void main(String[] args) {
		// Deshabilitar verificación SSL para desarrollo local
		SSLTrustManager.disableSSLVerification();
		SpringApplication.run(CopayagentApplication.class, args);
	}

}
