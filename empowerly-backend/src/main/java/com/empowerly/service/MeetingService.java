package com.empowerly.service;

import com.empowerly.dto.CreateMeetingRequest;
import com.empowerly.dto.MeetingResponse;
import com.empowerly.model.Meeting;
import com.empowerly.model.MeetingParticipant;
import com.empowerly.model.User;
import com.empowerly.repository.MeetingParticipantRepository;
import com.empowerly.repository.MeetingRepository;
import com.empowerly.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class MeetingService {

    private final MeetingRepository meetingRepository;
    private final MeetingParticipantRepository participantRepository;
    private final UserRepository userRepository;
    private final AuditLogService auditLogService;
    private final NoticeService notices;

    public MeetingResponse createMeeting(CreateMeetingRequest request, String hostId) {
        // Create meeting
        Meeting meeting = new Meeting();
        meeting.setTitle(request.getTitle());
        meeting.setDescription(request.getDescription());
        meeting.setHostId(hostId);
        meeting.setScheduledTime(request.getScheduledTime());
        meeting.setDuration(request.getDuration());
        meeting.setStatus(Meeting.MeetingStatus.SCHEDULED);
        meeting.setMeetingLink(generateMeetingLink());
        meeting.setCreatedAt(LocalDateTime.now());

        // Add participant IDs to meeting
        if (request.getParticipantIds() != null && !request.getParticipantIds().isEmpty()) {
            List<String> participantIds = new ArrayList<>();
            for (String participantId : request.getParticipantIds()) {
                if (!participantId.equals(hostId)) {
                    participantIds.add(participantId);
                }
            }
            meeting.setParticipantIds(participantIds);
        }

        meeting = meetingRepository.save(meeting);

        // Create participant records
        if (request.getParticipantIds() != null && !request.getParticipantIds().isEmpty()) {
            for (String participantId : request.getParticipantIds()) {
                if (!participantId.equals(hostId)) {
                    MeetingParticipant participant = new MeetingParticipant(meeting.getId(), participantId);
                    participantRepository.save(participant);
                }
            }
        }

        auditLogService.logAction(
                hostId,
                "MEETING_CREATE",
                "MEETING",
                meeting.getId(),
                "Meeting scheduled: " + meeting.getTitle(),
                Map.of("scheduledTime", meeting.getScheduledTime().toString(), "duration", meeting.getDuration()),
                null,
                null);

        notices.meetingPlanned(meeting);
        return convertToResponse(meeting);
    }

    public List<MeetingResponse> getUserMeetings(String userId) {
        List<Meeting> meetings = meetingRepository.findAllMeetingsByUser(userId);

        return convertToResponses(meetings);
    }

    public List<MeetingResponse> getUpcomingMeetings(String userId) {
        LocalDateTime now = LocalDateTime.now();
        List<Meeting> hostMeetings = meetingRepository.findUpcomingMeetingsByHost(userId, now);
        List<Meeting> participantMeetings = meetingRepository.findUpcomingMeetingsByParticipant(userId, now);

        hostMeetings.addAll(participantMeetings);

        return convertToResponses(hostMeetings.stream().distinct().toList());
    }

    /** The host, anyone invited, and anyone who came in through the link. */
    private boolean isMember(Meeting meeting, String userId) {
        return userId.equals(meeting.getHostId())
                || (meeting.getParticipantIds() != null && meeting.getParticipantIds().contains(userId))
                || participantRepository.findByMeetingIdAndUserId(meeting.getId(), userId).isPresent();
    }

    /** Whether this person may use the meeting's live call channel. */
    public boolean isMember(String meetingId, String userId) {
        return meetingRepository.findById(meetingId).map(m -> isMember(m, userId)).orElse(false);
    }

    public MeetingResponse getMeetingById(String meetingId, String userId) {
        Meeting meeting = meetingRepository.findById(meetingId)
                .orElseThrow(() -> new RuntimeException("Meeting not found"));
        // The response carries the join link, so an id alone must not be enough to read it
        if (!isMember(meeting, userId)) {
            throw new AccessDeniedException("You are not part of this meeting");
        }
        return convertToResponse(meeting);
    }

    public MeetingResponse getMeetingByLink(String meetingLink) {
        Meeting meeting = meetingRepository.findByMeetingLink(meetingLink)
                .orElseThrow(() -> new RuntimeException("Meeting not found"));
        return convertToResponse(meeting);
    }

    public void inviteParticipants(String meetingId, List<String> userIds, String requesterId) {
        Meeting meeting = meetingRepository.findById(meetingId)
                .orElseThrow(() -> new RuntimeException("Meeting not found"));
        if (!requesterId.equals(meeting.getHostId())) {
            throw new AccessDeniedException("Only the host can invite people");
        }

        List<String> currentParticipants = meeting.getParticipantIds();
        if (currentParticipants == null) {
            currentParticipants = new ArrayList<>();
        }

        for (String userId : userIds) {
            // Check if already invited
            if (!currentParticipants.contains(userId) &&
                    participantRepository.findByMeetingIdAndUserId(meetingId, userId).isEmpty()) {

                currentParticipants.add(userId);
                MeetingParticipant participant = new MeetingParticipant(meetingId, userId);
                participantRepository.save(participant);
            }
        }

        meeting.setParticipantIds(currentParticipants);
        meetingRepository.save(meeting);
    }

    public void joinMeeting(String meetingId, String userId, String meetingLink) {
        Meeting meeting = meetingRepository.findById(meetingId)
                .orElseThrow(() -> new RuntimeException("Meeting not found"));
        // People who weren't invited need the link, not just the id
        boolean hasLink = meetingLink != null && meetingLink.equals(meeting.getMeetingLink());
        if (!hasLink && !isMember(meeting, userId)) {
            throw new AccessDeniedException("You need an invitation or the meeting link");
        }

        // Update meeting status if first participant
        if (meeting.getStatus() == Meeting.MeetingStatus.SCHEDULED) {
            meeting.setStatus(Meeting.MeetingStatus.IN_PROGRESS);
            meeting.setStartedAt(LocalDateTime.now());
            meetingRepository.save(meeting);
        }

        // Update participant status
        MeetingParticipant participant = participantRepository
                .findByMeetingIdAndUserId(meetingId, userId)
                .orElseGet(() -> new MeetingParticipant(meetingId, userId));

        participant.setStatus(MeetingParticipant.ParticipantStatus.JOINED);
        participant.setJoinedAt(LocalDateTime.now());
        participantRepository.save(participant);

        auditLogService.logAction(
                userId,
                "MEETING_JOIN",
                "MEETING",
                meetingId,
                "Joined meeting: " + meeting.getTitle(),
                null,
                null,
                null);
    }

    public void leaveMeeting(String meetingId, String userId) {
        MeetingParticipant participant = participantRepository
                .findByMeetingIdAndUserId(meetingId, userId)
                .orElseThrow(() -> new RuntimeException("Participant not found"));

        participant.setStatus(MeetingParticipant.ParticipantStatus.LEFT);
        participant.setLeftAt(LocalDateTime.now());
        participantRepository.save(participant);

        auditLogService.logAction(
                userId,
                "MEETING_LEAVE",
                "MEETING",
                meetingId,
                "Left meeting",
                null,
                null,
                null);

        // Don't auto-end meeting - let users rejoin until host ends it or duration
        // expires
    }

    public void endMeeting(String meetingId, String hostId) {
        Meeting meeting = meetingRepository.findById(meetingId)
                .orElseThrow(() -> new RuntimeException("Meeting not found"));

        if (!meeting.getHostId().equals(hostId)) {
            throw new RuntimeException("Only host can end the meeting");
        }

        meeting.setStatus(Meeting.MeetingStatus.ENDED);
        meeting.setEndedAt(LocalDateTime.now());
        meetingRepository.save(meeting);

        // Update all joined participants to left
        List<MeetingParticipant> participants = participantRepository.findByMeetingId(meetingId);
        for (MeetingParticipant participant : participants) {
            if (participant.getStatus() == MeetingParticipant.ParticipantStatus.JOINED) {
                participant.setStatus(MeetingParticipant.ParticipantStatus.LEFT);
                participant.setLeftAt(LocalDateTime.now());
            }
        }
        participantRepository.saveAll(participants);

        auditLogService.logAction(
                hostId,
                "MEETING_END",
                "MEETING",
                meetingId,
                "Meeting ended: " + meeting.getTitle(),
                Map.of("duration", meeting.getDuration()),
                null,
                null);
    }

    public void updateParticipantStatus(String meetingId, String userId, String status, String requesterId) {
        if (!requesterId.equals(userId)) {
            throw new AccessDeniedException("You can only answer your own invitation");
        }
        // Joining and leaving have their own endpoints
        if (!"ACCEPTED".equals(status) && !"DECLINED".equals(status)) {
            throw new AccessDeniedException("An invitation can only be accepted or declined");
        }
        MeetingParticipant participant = participantRepository
                .findByMeetingIdAndUserId(meetingId, userId)
                .orElseThrow(() -> new RuntimeException("Participant not found"));

        participant.setStatus(MeetingParticipant.ParticipantStatus.valueOf(status));
        participantRepository.save(participant);
    }

    public void clearAllUserMeetings(String userId) {
        // Find all meetings where user is host or participant
        List<Meeting> userMeetings = meetingRepository.findAllMeetingsByUser(userId);

        // Delete meetings where user is the host
        List<Meeting> hostedMeetings = userMeetings.stream()
                .filter(meeting -> meeting.getHostId().equals(userId))
                .collect(Collectors.toList());

        for (Meeting meeting : hostedMeetings) {
            // Delete all participants for this meeting
            participantRepository.deleteByMeetingId(meeting.getId());
            // Delete the meeting itself
            meetingRepository.delete(meeting);
        }

        // For meetings where user is just a participant, remove their participant
        // record
        List<MeetingParticipant> participantRecords = participantRepository.findByUserId(userId);
        participantRepository.deleteAll(participantRecords);
    }

    private String generateMeetingLink() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    private MeetingResponse convertToResponse(Meeting meeting) {
        return convertToResponses(List.of(meeting)).get(0);
    }

    /** However many meetings there are, this takes one lookup for the guests and one for everyone's names. */
    private List<MeetingResponse> convertToResponses(List<Meeting> meetings) {
        if (meetings.isEmpty()) {
            return List.of();
        }
        List<MeetingParticipant> guests = participantRepository
                .findByMeetingIdIn(meetings.stream().map(Meeting::getId).toList());
        Map<String, User> people = userRepository.byId(Stream.concat(
                meetings.stream().map(Meeting::getHostId), guests.stream().map(MeetingParticipant::getUserId)).toList());
        Map<String, List<MeetingParticipant>> byMeeting = guests.stream()
                .collect(Collectors.groupingBy(MeetingParticipant::getMeetingId));
        return meetings.stream()
                .map(m -> convertToResponse(m, byMeeting.getOrDefault(m.getId(), List.of()), people))
                .toList();
    }

    private static MeetingResponse convertToResponse(Meeting meeting, List<MeetingParticipant> participants,
            Map<String, User> people) {
        MeetingResponse response = new MeetingResponse();
        response.setId(meeting.getId());
        response.setTitle(meeting.getTitle());
        response.setDescription(meeting.getDescription());
        response.setHostId(meeting.getHostId());
        response.setScheduledTime(meeting.getScheduledTime());
        response.setDuration(meeting.getDuration());
        response.setStatus(meeting.getStatus());
        response.setMeetingLink(meeting.getMeetingLink());
        response.setCreatedAt(meeting.getCreatedAt());
        response.setStartedAt(meeting.getStartedAt());
        response.setEndedAt(meeting.getEndedAt());

        // Get host name
        Optional.ofNullable(people.get(meeting.getHostId())).ifPresent(host -> response.setHostName(host.getName()));

        // Get participants
        List<MeetingResponse.ParticipantInfo> participantInfos = participants.stream()
                .map(p -> {
                    MeetingResponse.ParticipantInfo info = new MeetingResponse.ParticipantInfo();
                    info.setUserId(p.getUserId());
                    info.setStatus(p.getStatus().name());
                    info.setJoinedAt(p.getJoinedAt());

                    Optional.ofNullable(people.get(p.getUserId())).ifPresent(user -> info.setUserName(user.getName()));

                    return info;
                })
                .collect(Collectors.toList());

        response.setParticipants(participantInfos);
        response.setActiveParticipantCount(
                (int) participantInfos.stream()
                        .filter(p -> "JOINED".equals(p.getStatus()))
                        .count());

        return response;
    }
}
