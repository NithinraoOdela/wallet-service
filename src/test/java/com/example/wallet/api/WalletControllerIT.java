package com.example.wallet.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Testcontainers
class WalletControllerIT {

	@Container
	static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17").withDatabaseName("wallet_test")
			.withUsername("test").withPassword("test");

	@DynamicPropertySource
	static void overrideProps(DynamicPropertyRegistry registry) {
		registry.add("spring.datasource.url", postgres::getJdbcUrl);
		registry.add("spring.datasource.username", postgres::getUsername);
		registry.add("spring.datasource.password", postgres::getPassword);
	}

	@Autowired
	private MockMvc mockMvc;

	@Test
	void contextLoads() {
		// Sanity test – app + DB + Liquibase start successfully
	}

	@Test
	void depositMoney_success() throws Exception {
		String walletId = "11111111-1111-1111-1111-111111111111";

		String body = """
				{
				  "walletId": "%s",
				  "operationType": "DEPOSIT",
				  "amount": 1000
				}
				""".formatted(walletId);

		mockMvc.perform(post("/api/v1/wallet").contentType("application/json").content(body))
				.andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/wallets/{id}", walletId)).andExpect(status().isOk())
				.andExpect(jsonPath("$.balance").value(1000));
	}

	@Test
	void withdrawMoney_success() throws Exception {
		String walletId = "22222222-2222-2222-2222-222222222222";

		mockMvc.perform(post("/api/v1/wallet").contentType("application/json").content("""
				{
				  "walletId": "%s",
				  "operationType": "DEPOSIT",
				  "amount": 2000
				}
				""".formatted(walletId))).andExpect(status().isOk());

		mockMvc.perform(post("/api/v1/wallet").contentType("application/json").content("""
				{
				  "walletId": "%s",
				  "operationType": "WITHDRAW",
				  "amount": 500
				}
				""".formatted(walletId))).andExpect(status().isOk());

		mockMvc.perform(get("/api/v1/wallets/{id}", walletId)).andExpect(jsonPath("$.balance").value(1500));
	}

	@Test
	void withdraw_insufficientFunds() throws Exception {
		String walletId = "33333333-3333-3333-3333-333333333333";

		// First, create wallet with 0 balance (or deposit 0)
		mockMvc.perform(post("/api/v1/wallet").contentType("application/json").content("""
				{
				  "walletId": "%s",
				  "operationType": "DEPOSIT",
				  "amount": 1
				}
				""".formatted(walletId))).andExpect(status().isOk());

		// Now try to withdraw more than balance
		mockMvc.perform(post("/api/v1/wallet").contentType("application/json").content("""
				{
				  "walletId": "%s",
				  "operationType": "WITHDRAW",
				  "amount": 100
				}
				""".formatted(walletId))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").exists());
	}

	@Test
	void concurrentWithdrawals_shouldNotOverdrawWallet() throws Exception {
		String walletId = "44444444-4444-4444-4444-444444444444";

		// 1️⃣ Deposit initial balance = 1000
		mockMvc.perform(post("/api/v1/wallet").contentType("application/json").content("""
				{
				  "walletId": "%s",
				  "operationType": "DEPOSIT",
				  "amount": 1000
				}
				""".formatted(walletId))).andExpect(status().isOk());

		int threads = 20;
		ExecutorService executor = Executors.newFixedThreadPool(threads);
		CountDownLatch latch = new CountDownLatch(threads);

		AtomicInteger successCount = new AtomicInteger();
		AtomicInteger failureCount = new AtomicInteger();

		// 2️⃣ Fire 20 concurrent withdrawals of 100
		for (int i = 0; i < threads; i++) {
			executor.submit(() -> {
				try {
					mockMvc.perform(post("/api/v1/wallet").contentType("application/json").content("""
							{
							  "walletId": "%s",
							  "operationType": "WITHDRAW",
							  "amount": 100
							}
							""".formatted(walletId))).andDo(result -> {
						if (result.getResponse().getStatus() == 200) {
							successCount.incrementAndGet();
						} else if (result.getResponse().getStatus() == 400) {
							failureCount.incrementAndGet();
						}
					});
				} catch (Exception e) {
					// Any exception here is a failure
					failureCount.incrementAndGet();
				} finally {
					latch.countDown();
				}
			});
		}

		latch.await();
		executor.shutdown();

		// 3️⃣ Validate outcomes
		assertEquals(10, successCount.get(), "Exactly 10 withdrawals should succeed");
		assertEquals(10, failureCount.get(), "Exactly 10 withdrawals should fail");

		// 4️⃣ Final balance must be 0
		mockMvc.perform(get("/api/v1/wallets/{id}", walletId)).andExpect(status().isOk())
				.andExpect(jsonPath("$.balance").value(0));
	}

	@Test
	void invalidJson_returns400() throws Exception {
		mockMvc.perform(post("/api/v1/wallet").contentType("application/json").content("{ invalid json }"))
				.andExpect(status().isBadRequest());
	}



	@Test
	void deposit_negativeAmount_returns400() throws Exception {
		String walletId = "88888888-8888-8888-8888-888888888888";

		String body = """
				{
				  "walletId": "%s",
				  "operationType": "DEPOSIT",
				  "amount": -100
				}
				""".formatted(walletId);

		mockMvc.perform(post("/api/v1/wallet").contentType("application/json").content(body))
				.andExpect(status().isBadRequest());
	}

	@Test
	void deposit_zeroAmount_returns400() throws Exception {
		String walletId = "99999999-9999-9999-9999-999999999999";

		String body = """
				{
				  "walletId": "%s",
				  "operationType": "DEPOSIT",
				  "amount": 0
				}
				""".formatted(walletId);

		mockMvc.perform(post("/api/v1/wallet").contentType("application/json").content(body))
				.andExpect(status().isBadRequest());
	}

	@Test
	void invalidOperationType_returns400() throws Exception {
		String walletId = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa";

		String body = """
				{
				  "walletId": "%s",
				  "operationType": "TRANSFER",
				  "amount": 100
				}
				""".formatted(walletId);

		mockMvc.perform(post("/api/v1/wallet").contentType("application/json").content(body))
				.andExpect(status().isBadRequest());
	}

	@Test
	void invalidUUID_returns400() throws Exception {
		String invalidUUID = "not-a-uuid";

		mockMvc.perform(get("/api/v1/wallets/{id}", invalidUUID)).andExpect(status().isBadRequest());
	}

	@Test
	void missingFields_returns400() throws Exception {
		String body = """
				{
				  "operationType": "DEPOSIT"
				}
				""";

		mockMvc.perform(post("/api/v1/wallet").contentType("application/json").content(body))
				.andExpect(status().isBadRequest());
	}

}
