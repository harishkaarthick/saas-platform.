package com.saas.platform.notification;

import com.saas.platform.user.User;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {
    private final NotificationRepository repository;
    private final JavaMailSender mailSender;

    public NotificationService(NotificationRepository repository, JavaMailSender mailSender) {
        this.repository = repository;
        this.mailSender = mailSender;
    }

    @Transactional
    public Notification notifyUser(User user, String title, String body, boolean sendEmail) {
        Notification notification = new Notification();
        notification.setTenant(user.getTenant());
        notification.setUser(user);
        notification.setTitle(title);
        notification.setBody(body);
        Notification saved = repository.save(notification);

        if (sendEmail) {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setTo(user.getEmail());
            message.setSubject(title);
            message.setText(body);
            mailSender.send(message);
        }
        return saved;
    }
}
