package com.foodrescue.deliveryservice;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles; // ⬅️ AJOUT

@SpringBootTest
@ActiveProfiles("test") // ⬅️ AJOUT : Force l'utilisation de application-test.yml (H2)
class DeliveryServiceApplicationTests {

	@Test
	void contextLoads() {
	}

}