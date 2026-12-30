package com.traveldna.backend.service;

import com.traveldna.backend.model.JoinTripRequest;
import com.traveldna.backend.model.TripInvitationResponse;
import com.traveldna.backend.model.TripResponse;
import com.traveldna.backend.model.TripRole;
import com.traveldna.backend.repository.TripRepository;
import com.traveldna.backend.repository.TripSharingRepository;
import com.traveldna.backend.security.CurrentUser;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@Transactional
public class TripSharingService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final TripAccess access;
    private final TripRepository trips;
    private final TripSharingRepository sharing;
    private final CurrentUser user;

    public TripInvitationResponse createInvitation(UUID id) {
        access.requireOwnerForUpdate(id);
        var bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        var code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        var expires = Instant.now().plus(7, ChronoUnit.DAYS);
        sharing.replaceInvitation(id, hash(code), expires);
        return new TripInvitationResponse(code, expires);
    }

    public TripResponse join(JoinTripRequest request) {
        var hash = hash(request.code());
        var candidate = sharing.findInvitation(hash).orElseThrow(this::unavailable);
        // All invitation/member mutations acquire the parent lock first, including acceptance and revocation.
        var trip = trips.findForUpdate(candidate.tripId()).orElseThrow(this::unavailable);
        var invitation = sharing.findInvitation(hash).orElseThrow(this::unavailable);
        var current = user.id();
        if (current.equals(trip.getOwnerId())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You already own this trip");
        if (invitation.acceptedBy() != null && !invitation.acceptedBy().equals(current)) throw unavailable();
        if (invitation.acceptedBy() == null && !invitation.expiresAt().isAfter(Instant.now())) throw unavailable();
        sharing.accept(trip.getId(), current);
        return TripResponse.from(trip, TripRole.VIEWER);
    }

    public void stopSharing(UUID id) {
        access.requireOwnerForUpdate(id);
        sharing.stopSharing(id);
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation is invalid or no longer available");
    }

    private static String hash(String code) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("Required SHA-256 support is unavailable"); }
    }
}
