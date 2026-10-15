package com.ccs.localllm.model;

/** Author of a chat message. */
public enum MessageRole {

    USER,
    ASSISTANT;

    public static MessageRole from(String stored) {
        for (MessageRole role : values()) {
            if (role.name().equalsIgnoreCase(stored)) {
                return role;
            }
        }
        return ASSISTANT;
    }
}
