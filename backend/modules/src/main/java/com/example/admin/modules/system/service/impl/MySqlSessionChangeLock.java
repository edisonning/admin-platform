package com.example.admin.modules.system.service.impl;

import com.example.admin.framework.security.port.SessionChangeLock;
import com.example.admin.modules.system.mapper.UserMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class MySqlSessionChangeLock implements SessionChangeLock {
    private final UserMapper users;

    public MySqlSessionChangeLock(UserMapper users) {
        this.users = users;
    }

    @Override
    public void hold(long userId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive()) {
            throw new IllegalStateException("Session change requires an active transaction");
        }
        if (!Integer.valueOf(1).equals(users.acquireSessionLock(userId))) {
            throw new IllegalStateException("Could not serialize account session changes");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                if (!Integer.valueOf(1).equals(users.releaseSessionLock(userId))) {
                    throw new IllegalStateException("Could not release account session lock");
                }
            }
        });
    }
}
