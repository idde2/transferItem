package de.eddi.transferItem.service;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Tracks active interactive in-world position editing sessions for players.
 */
public class PortalSetupService {

    private final Map<UUID, SetupSession> sessions = new HashMap<>();

    public void startSession(UUID playerId, String portalName, int positionIndex) {
        sessions.put(playerId, new SetupSession(portalName, positionIndex));
    }

    public Optional<SetupSession> getSession(UUID playerId) {
        return Optional.ofNullable(sessions.get(playerId));
    }

    public Optional<SetupSession> consumeSession(UUID playerId) {
        return Optional.ofNullable(sessions.remove(playerId));
    }

    public void clearSession(UUID playerId) {
        sessions.remove(playerId);
    }

    public void clearAll() {
        sessions.clear();
    }

    public record SetupSession(String portalName, int positionIndex) {
    }
}

