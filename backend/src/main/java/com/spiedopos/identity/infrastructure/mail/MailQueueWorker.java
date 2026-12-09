package com.spiedopos.identity.infrastructure.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class MailQueueWorker {
  private final MailQueueStore queue;
  private final RecoveryCrypto crypto;
  private final CodeMailer mailer;
  private final boolean enabled;

  public MailQueueWorker(
      MailQueueStore queue,
      RecoveryCrypto crypto,
      CodeMailer mailer,
      @Value("${spiedo.recovery.worker-enabled:true}") boolean enabled) {
    this.queue = queue;
    this.crypto = crypto;
    this.mailer = mailer;
    this.enabled = enabled;
  }

  @Scheduled(fixedDelayString = "${spiedo.recovery.poll-ms:5000}")
  public void tick() {
    if (enabled) drain();
  }

  public void drain() {
    if (!crypto.ready()) return;
    for (int n = 0; n < 5; n++) {
      var next = queue.claim();
      if (next.isEmpty()) return;
      var task = next.get();
      boolean sent = false;
      try {
        var content = crypto.decrypt(task.id(), task.encrypted());
        mailer.send(content.email(), content.code(), task.purpose());
        sent = true;
      } catch (Exception ex) {
        org.slf4j.LoggerFactory.getLogger(getClass())
            .warn(
                "No se pudo enviar un correo de acceso; revisa la configuración privada de Gmail.");
      }
      queue.complete(task, sent);
    }
  }

  @Scheduled(fixedDelay = 3600000, initialDelay = 3600000)
  public void cleanup() {
    queue.cleanup();
  }
}
