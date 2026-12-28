package com.example.documentos.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class MailService {

    private final JavaMailSender mailSender;
    private final String fromAddress;

    public MailService(JavaMailSender mailSender,
                       @Value("${app.reminder.from-address}") String fromAddress) {
        this.mailSender = mailSender;
        this.fromAddress = fromAddress;
    }

    public void sendReminder(String to, String subject, String text) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(to);
        message.setSubject(subject);
        message.setText(text);
        mailSender.send(message);
    }

    public void sendVerificationEmail(String to, String verificationLink, long ttlHours) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(to);
        message.setSubject("Verifica tu correo electrónico en Gestor Documental");
        message.setText("Hola,\n\n"
                + "Confirma tu correo electrónico para activar tu cuenta en Gestor Documental. "
                + "El enlace es válido durante " + ttlHours + " horas:\n\n"
                + verificationLink + "\n\n"
                + "Si no has creado esta cuenta, puedes ignorar este mensaje.\n");
        mailSender.send(message);
    }
}
