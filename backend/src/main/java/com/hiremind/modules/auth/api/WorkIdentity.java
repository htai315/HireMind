package com.hiremind.modules.auth.api;

import java.util.UUID;

public interface WorkIdentity {
    record Actor(UUID id, String role) {}
    Actor actor(String session);
    String normalize(String email);
    void send(UUID user,String email);
    void confirm(UUID user,String email,String token);
}
