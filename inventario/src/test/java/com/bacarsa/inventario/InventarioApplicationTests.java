package com.bacarsa.inventario;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(properties = {
		"app.stock.codigo-interno.backfill=false",
		// Clave solo para este test de contexto: la real viene de APP_CRYPTO_SECRET_KEY.
		"app.security.crypto.secret-key=clave-solo-para-test-de-contexto"
})
class InventarioApplicationTests {

	@Test
	void contextLoads() {
	}

}
