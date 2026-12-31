package com.traveldna.backend.service;

import com.traveldna.backend.model.JoinTripRequest;
import com.traveldna.backend.model.TripInvitationResponse;
import com.traveldna.backend.model.TripResponse;
import com.traveldna.backend.model.TripRole;
import com.traveldna.backend.model.TripGroupPage;
import com.traveldna.backend.model.TripMemberResponse;
import com.traveldna.backend.model.MemberNameRequest;
import com.traveldna.backend.model.MemberRoleRequest;
import com.traveldna.backend.model.TripChanged;
import org.springframework.context.ApplicationEventPublisher;
import com.traveldna.backend.entity.Trip;
import org.springframework.data.domain.Pageable;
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
    private final ApplicationEventPublisher events;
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
        if (sharing.isBlocked(trip.getId(), current)) throw unavailable();
        if (!sharing.isMember(trip.getId(), current)) {
            if (!invitation.expiresAt().isAfter(Instant.now())) throw unavailable();
            sharing.accept(trip.getId(), current, request.displayName() == null
                    ? "Traveler " + current.toString().substring(0, 8) : request.displayName());
            events.publishEvent(new TripChanged(trip.getId()));
        }
        return TripResponse.from(trip, access.role(trip));
    }

    @Transactional(readOnly = true)
    public TripGroupPage group(UUID id, Pageable page) {
        var trip = access.requireReadable(id);
        if (page.getOffset() > Integer.MAX_VALUE) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Page offset is too large");
        var count = sharing.memberCount(id);
        var members = sharing.members(id, user.id(), page.getPageSize(), page.getOffset());
        var owner = new TripMemberResponse(trip.getOwnerId(), "Trip owner", TripRole.OWNER, user.id().equals(trip.getOwnerId()));
        var self = owner.currentUser() ? owner : sharing.member(id, user.id()).orElseThrow(this::unavailable);
        return new TripGroupPage(owner, self, members, page.getPageNumber(), page.getPageSize(),
                page.getOffset() + members.size() < count, count, (int) Math.ceilDiv(count, page.getPageSize()));
    }

    public void removeMember(UUID id, UUID memberId) {
        var trip = access.requireOwnerForUpdate(id);
        if (memberId.equals(trip.getOwnerId())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The owner cannot be removed");
        sharing.removeMember(id, memberId, true);
        events.publishEvent(new TripChanged(id, true));
    }

    public void changeRole(UUID id, UUID memberId, MemberRoleRequest request) {
        var trip = access.requireOwnerForUpdate(id);
        if (request.role() == TripRole.OWNER || memberId.equals(trip.getOwnerId()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Ownership cannot be changed here");
        var member = sharing.member(id, memberId).orElseThrow(
                () -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Member not found"));
        if (member.role() == request.role()) return;
        sharing.updateRole(id, memberId, request.role());
        events.publishEvent(new TripChanged(id, true));
    }

    public void leave(UUID id) {
        requireMemberForUpdate(id);
        sharing.removeMember(id, user.id(), false);
        events.publishEvent(new TripChanged(id, true));
    }

    public void rename(UUID id, MemberNameRequest request) {
        requireMemberForUpdate(id);
        sharing.rename(id, user.id(), request.displayName());
        events.publishEvent(new TripChanged(id));
    }

    private Trip requireMemberForUpdate(UUID id) {
        access.requireReadable(id);
        var trip = trips.findForUpdate(id).orElseThrow(this::unavailable);
        if (user.id().equals(trip.getOwnerId())) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The owner manages the trip");
        if (!sharing.isMember(id, user.id())) throw unavailable();
        return trip;
    }

    public void stopSharing(UUID id) {
        access.requireOwnerForUpdate(id);
        sharing.stopSharing(id);
        events.publishEvent(new TripChanged(id, true));
    }

    private ResponseStatusException unavailable() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation is invalid or no longer available");
    }

    private static String hash(String code) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(code.getBytes(StandardCharsets.UTF_8))); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("Required SHA-256 support is unavailable"); }
    }
}
