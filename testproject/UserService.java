package com.example.service;

import java.util.*;

public class UserService {
    private UserRepository repo;
    private NotificationService notifier;

    public UserService(UserRepository repo, NotificationService notifier) {
        this.repo = repo;
        this.notifier = notifier;
    }

    public User createUser(String name, String email) {
        validateEmail(email);
        User user = new User(name, email);
        repo.save(user);
        notifier.sendWelcome(user);
        logAction("created user: " + name);
        return user;
    }

    public User findById(int id) {
        return repo.findById(id);
    }

    public List<User> findAll() {
        List<User> users = repo.findAll();
        Collections.sort(users);
        return users;
    }

    public void deleteUser(int id) {
        User user = findById(id);
        if (user != null) {
            repo.delete(user);
            notifier.sendGoodbye(user);
            logAction("deleted user: " + user.getName());
        }
    }

    private void validateEmail(String email) {
        if (email == null || !email.contains("@")) {
            throw new IllegalArgumentException("Invalid email");
        }
    }

    private void logAction(String message) {
        System.out.println("[UserService] " + message);
    }
}
