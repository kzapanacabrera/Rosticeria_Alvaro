package com.spiedopos.identity.infrastructure.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Component;

@Component
public class SmtpCodeMailer implements CodeMailer {
  private final JavaMailSender sender;
  private final boolean enabled;
  private final String from;

  public SmtpCodeMailer(
      JavaMailSender sender,
      @Value("${spiedo.recovery.mail-enabled:false}") boolean enabled,
      @Value("${spring.mail.username:}") String username,
      @Value("${spring.mail.password:}") String password,
      @Value("${spiedo.recovery.from:}") String from) {
    this.sender = sender;
    this.from = from;
    this.enabled = enabled && !username.isBlank() && !password.isBlank() && !from.isBlank();
  }

  public boolean ready() {
    return enabled;
  }

  public void send(String email, String code, String purpose) {
    if (!enabled) throw new IllegalStateException("Envío de correo sin configurar.");
    var message = new SimpleMailMessage();
    message.setFrom(from);
    message.setTo(email);
    message.setSubject(
        purpose.equals("VERIFICAR_CORREO")
            ? "Betty · Verifica tu correo de recuperación"
            : "Betty · Código para cambiar tu contraseña");
    message.setText(
        "Tu código de Rosticería Betty es: "
            + code
            + "\n\nVence en 10 minutos y solo puede usarse una vez.\nEscríbelo en la página donde lo solicitaste. No compartas este código.\n\nSi no lo solicitaste, puedes ignorar este mensaje. Tu contraseña no cambió.");
    sender.send(message);
  }
}
