package com.carrefour.loyalty.adapter.in.scheduler;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.carrefour.loyalty.application.LoyaltyService;

class ExpirationJobTest {

	@Test
	void processes_every_customer_with_points() {
		FakeLoyaltyService service = new FakeLoyaltyService(null);

		new ExpirationJob(service).run();

		assertThat(service.processed).containsExactly("client-1", "client-2", "client-3");
	}

	@Test
	void a_failing_customer_does_not_stop_the_others() {
		FakeLoyaltyService service = new FakeLoyaltyService("client-2");

		new ExpirationJob(service).run();

		assertThat(service.processed).containsExactly("client-1", "client-3");
	}

	/** Faux service : 3 clients à traiter, dont un qui peut être en erreur. */
	private static class FakeLoyaltyService extends LoyaltyService {

		private String failingCustomer;
		private List<String> processed = new ArrayList<>();

		FakeLoyaltyService(String failingCustomer) {
			super(null, null, null, null);
			this.failingCustomer = failingCustomer;
		}

		@Override
		public List<String> findCustomersWithPoints() {
			return List.of("client-1", "client-2", "client-3");
		}

		@Override
		public void processExpiration(String customerId) {
			if (customerId.equals(failingCustomer)) {
				throw new IllegalStateException("panne");
			}
			processed.add(customerId);
		}
	}
}
