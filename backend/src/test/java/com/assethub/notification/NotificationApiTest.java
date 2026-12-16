package com.assethub.notification;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.assethub.support.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
class NotificationApiTest {

	@MockitoBean JavaMailSender mail;

	@Autowired NotificationApi notifications;

	@Autowired PlatformTransactionManager transactions;

	@Test
	void sendsOnlyAfterCommit() {
		var tx = new TransactionTemplate(transactions);
		tx.executeWithoutResult(s -> {
			notifications.email("a@example.com", "Rolled back", "x");
			s.setRollbackOnly();
		});
		verify(mail, never()).send(any(SimpleMailMessage.class));
		tx.executeWithoutResult(s -> {
			notifications.email("a@example.com", "Committed", "x");
			verify(mail, never()).send(any(SimpleMailMessage.class));
		});
		verify(mail).send(any(SimpleMailMessage.class));
	}

}
