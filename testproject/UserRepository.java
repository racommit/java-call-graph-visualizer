package com.example.repository;

import java.util.*;

public class UserRepository {
    private Map<Integer, User> store = new HashMap<>();
    private int nextId = 1;

    public User save(User user) {
        user.setId(nextId++);
        store.put(user.getId(), user);
        return user;
    }

    public User findById(int id) {
        return store.get(id);
    }

    public List<User> findAll() {
        return new ArrayList<>(store.values());
    }

    public void delete(User user) {
        store.remove(user.getId());
    }
}
