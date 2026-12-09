package com.learning.rag;

import com.learning.rag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.Test;

// Hermetic: test profile, no .env, no real provider client, no file polling (M1.1-A, TEST-003)
@HermeticSpringBootTest
class DocumentIngestionServiceApplicationTests {

	@Test
	void contextLoads() {
	}

}
