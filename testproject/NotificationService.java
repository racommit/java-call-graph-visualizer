package com.example.service;

public class NotificationService {
    private EmailClient emailClient;

    public NotificationService(EmailClient emailClient) {
        this.emailClient = emailClient;
    }

    public void sendWelcome(User user) {
        String body = formatTemplate("welcome", user.getName());
        emailClient.send(user.getEmail(), "Welcome!", body);
        logNotification("welcome", user);
    }

    public void sendGoodbye(User user) {
        String body = formatTemplate("goodbye", user.getName());
        emailClient.send(user.getEmail(), "Goodbye", body);
        logNotification("goodbye", user);
    }

    private String formatTemplate(String template, String name) {
        return "Dear " + name + ", template=" + template;
    }

    private void logNotification(String type, User user) {
        System.out.println("[Notification] " + type + " -> " + user.getEmail());
    }
}
