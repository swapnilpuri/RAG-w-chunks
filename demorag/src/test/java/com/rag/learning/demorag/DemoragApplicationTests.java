package com.rag.learning.demorag;

import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.Test;

// Hermetic: test profile, no .env, mocked provider beans, no real Google GenAI client (M1.1-A, TEST-003)
@HermeticSpringBootTest
class DemoragApplicationTests {

	@Test
	void contextLoads() {
	}

}
