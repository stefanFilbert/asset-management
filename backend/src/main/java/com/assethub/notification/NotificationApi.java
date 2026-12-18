package com.assethub.notification;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** Entry point for other modules: email (FR-NTF-01). */
@Component
public class NotificationApi {

	private static final Logger log = LoggerFactory.getLogger(NotificationApi.class);

	private final JavaMailSender mail;

	private final String from;

	private final Counter failed;

	NotificationApi(JavaMailSender mail, @Value("${assethub.mail.from}") String from, MeterRegistry meters) {
		this.mail = mail;
		this.from = from;
		this.failed = Counter.builder("assethub.notifications.failed").description("E-mails the SMTP server did not accept")
			.tag("channel", "email").register(meters);
	}

	/**
	 * Plain-text email, sent after the caller's transaction commits (never for a rolled-back change), or at once
	 * outside a transaction. A failed send is logged, not thrown: the change it reports has already been saved.
	 */
	// shortcut: no retry when SMTP is down; users resend from the Assignments page. Add the Modulith event publication registry when more events notify.
	public void email(String to, String subject, String body) {
		Runnable send = () -> {
			var message = new SimpleMailMessage();
			message.setFrom(from);
			message.setTo(to);
			message.setSubject(subject);
			message.setText(body);
			try {
				mail.send(message);
			}
			catch (MailException e) {
				failed.increment(); // alerted on (SRS §5.7): assethub_notifications_failed_total
				log.warn("Email \"{}\" to {} not sent", subject, to, e);
			}
		};
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			send.run();
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
			@Override
			public void afterCommit() {
				send.run();
			}
		});
	}

}
