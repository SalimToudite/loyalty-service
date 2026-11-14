package com.carrefour.loyalty.config;

import java.time.Clock;

import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.EnableScheduling;

import com.carrefour.loyalty.application.LoyaltyAccountRepository;
import com.carrefour.loyalty.application.LoyaltyEventPublisher;
import com.carrefour.loyalty.application.LoyaltyService;
import com.carrefour.loyalty.domain.LoyaltyRules;

/** Assemble l'application : crée les objets du domaine et de l'application, qui ne dépendent pas de Spring. */
@Configuration
@EnableScheduling
public class LoyaltyConfiguration {

	/** Les règles sont lues dans application.yml (section loyalty.rules). */
	@Bean
	public LoyaltyRules loyaltyRules(Environment environment) {
		return Binder.get(environment).bind("loyalty.rules", LoyaltyRules.class).get();
	}

	@Bean
	public Clock clock() {
		return Clock.systemUTC();
	}

	@Bean
	public LoyaltyService loyaltyService(LoyaltyAccountRepository repository, LoyaltyEventPublisher publisher,
			LoyaltyRules rules, Clock clock) {
		return new LoyaltyService(repository, publisher, rules, clock);
	}
}
