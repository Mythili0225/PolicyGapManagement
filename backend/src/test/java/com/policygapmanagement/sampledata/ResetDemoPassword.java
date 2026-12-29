package com.policygapmanagement.sampledata;

import java.util.List;

import javax.sql.DataSource;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Replaces the password of {@code officer_demo} in the local database, and changes nothing else. Run it through
 * {@code scripts/Reset-DemoPassword.ps1}. Like {@link RegisterSampleData}, it is never packaged with the
 * application.
 */
public final class ResetDemoPassword {

	private ResetDemoPassword() {
	}

	public static void main(String[] args) {
		RegisterSampleData.runLocally(args, "The password was not changed.", (database, settings) -> {
			reset(database, settings.getProperty("NEW_DEMO_OFFICER_PASSWORD"));
			System.out.println("The password of officer_demo was changed. Restart the backend to end open sessions.");
		});
	}

	static void reset(DataSource database, String password) {
		String hash = SampleDataRegistration.hash(password);
		JdbcTemplate jdbc = new JdbcTemplate(database);
		new TransactionTemplate(new JdbcTransactionManager(database)).executeWithoutResult(status -> {
			List<String> current = jdbc.queryForList(
					"select password_hash from officer where login_name = ? for update", String.class,
					SampleDataRegistration.LOGIN_NAME);
			if (current.isEmpty()) {
				throw new IllegalStateException("officer_demo is not registered yet.");
			}
			if (PasswordEncoderFactories.createDelegatingPasswordEncoder().matches(password, current.getFirst())) {
				throw new IllegalStateException("The new password must differ from the current one.");
			}
			jdbc.update("update officer set password_hash = ? where login_name = ?", hash,
					SampleDataRegistration.LOGIN_NAME);
		});
	}

}
