package com.empowerly.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.IntStream;

import org.aopalliance.intercept.MethodInvocation;
import org.bson.Document;
import org.bson.conversions.Bson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.QueryMapper;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.test.util.ReflectionTestUtils;

import com.empowerly.dto.MeetingResponse;
import com.empowerly.model.*;
import com.empowerly.repository.*;
import com.empowerly.service.ChatService;
import com.empowerly.service.MeetingService;
import com.empowerly.service.PerformanceReviewService;
import com.mongodb.DBRef;
import com.mongodb.client.FindIterable;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.MongoDatabase;

/** Lists must not ask the database again for every row. The database is a stand-in that counts its visits. */
class FewerTripsTest {

    private final List<String> trips = new ArrayList<>();
    private MappingMongoConverter converter;
    private MongoMappingContext context;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void database() throws Exception {
        MongoCollection<Document> users = mock(MongoCollection.class);
        when(users.find(any(Bson.class))).thenAnswer(call -> {
            String id = ((Bson) call.getArgument(0)).toBsonDocument().getString("_id").getValue();
            trips.add(id);
            FindIterable<Document> found = mock(FindIterable.class, RETURNS_SELF);
            when(found.first()).thenReturn(id.equals("gone") ? null : person(id));
            return found;
        });
        when(users.find()).thenAnswer(call -> {
            trips.add("everyone");
            FindIterable<Document> found = mock(FindIterable.class, RETURNS_SELF);
            doAnswer(each -> {
                IntStream.range(0, 20).forEach(i -> ((Consumer<Document>) each.getArgument(0)).accept(person("p" + i)));
                return null;
            }).when(found).forEach(any());
            return found;
        });
        MongoDatabase db = mock(MongoDatabase.class);
        when(db.getCollection(eq("users"), eq(Document.class))).thenReturn(users);
        when(db.getCollection("users")).thenReturn(users);
        MongoDatabaseFactory factory = mock(MongoDatabaseFactory.class);
        when(factory.getMongoDatabase()).thenReturn(db);
        when(factory.getExceptionTranslator()).thenReturn(new org.springframework.data.mongodb.core.MongoExceptionTranslator());
        MongoCustomConversions conversions = new MongoCustomConversions(List.of());
        context = new MongoMappingContext();
        context.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        converter = new LinkedRecords().mappingMongoConverter(factory, context, conversions);
        converter.afterPropertiesSet();
    }

    private static Document person(String id) {
        return new Document("_id", id).append("name", "Name " + id);
    }

    /** Reads one attendance row per id, the way a repository call does. */
    private List<String> read(String... ids) throws Throwable {
        MethodInvocation call = mock(MethodInvocation.class);
        when(call.proceed()).thenAnswer(i -> Arrays.stream(ids)
                .map(id -> converter.read(Attendance.class, new Document("_id", "row").append("user", new DBRef("users", id))))
                .map(a -> a.getUser() == null ? "nobody" : a.getUser().getName()).toList());
        @SuppressWarnings("unchecked")
        List<String> names = (List<String>) LinkedRecords.SCOPE.invoke(call);
        return names;
    }

    @Test
    void onePersonIsFetchedOnceHoweverManyRowsTheyHave() throws Throwable {
        String[] rows = new String[200];
        Arrays.fill(rows, "p1");
        assertEquals(200, read(rows).stream().filter("Name p1"::equals).count());
        assertEquals(List.of("p1"), trips);
    }

    @Test
    void manyPeopleAreFetchedTogether() throws Throwable {
        String[] rows = IntStream.range(0, 200).mapToObj(i -> "p" + i % 20).toArray(String[]::new);
        List<String> names = read(rows);
        assertEquals(List.of("p0", "p1", "p2", "everyone"), trips);
        for (int i = 0; i < rows.length; i++) {
            assertEquals("Name " + rows[i], names.get(i));
        }
    }

    @Test
    void deletedPeopleStayEmptyAndAreAskedForOnce() throws Throwable {
        assertEquals(List.of("nobody", "Name p1", "nobody"), read("gone", "p1", "gone"));
        assertEquals(List.of("gone", "p1"), trips);
        assertEquals("nobody", read("p1", "p2", "p3", "p4", "gone").get(4));
    }

    @Test
    void nothingIsRememberedAfterTheCallEvenWhenItFails() throws Throwable {
        read("p1");
        read("p1");
        assertEquals(List.of("p1", "p1"), trips);
        MethodInvocation broken = mock(MethodInvocation.class);
        when(broken.proceed()).thenThrow(new IllegalStateException("down"));
        assertThrows(IllegalStateException.class, () -> LinkedRecords.SCOPE.invoke(broken));
        for (int i = 0; i < 2; i++) {
            converter.read(Attendance.class, new Document("user", new DBRef("users", "p1")));
        }
        assertEquals(4, trips.size());
    }

    @Test
    void leaveOfSeveralPeopleAndIndexesUseTheStoredShape() {
        QueryMapper mapper = new QueryMapper(converter);
        Document query = mapper.getMappedObject(
                Query.query(Criteria.where("employee").in(List.of(user("a"), user("b")))).getQueryObject(),
                context.getRequiredPersistentEntity(Leave.class));
        assertEquals(List.of(new DBRef("users", "a"), new DBRef("users", "b")),
                query.get("employee", Document.class).get("$in"));
        assertEquals(new Document("user", 1).append("checkInTime", 1), mapper.getMappedSort(
                new Document("user", 1).append("checkInTime", 1), context.getRequiredPersistentEntity(Attendance.class)));
        assertEquals(new Document("receiverId", 1).append("isRead", 1), mapper.getMappedSort(
                new Document("receiverId", 1).append("isRead", 1), context.getRequiredPersistentEntity(Message.class)));
    }

    private static User user(String id) {
        User u = new User();
        u.setId(id);
        u.setName("Name " + id);
        u.setDepartment(User.Department.values()[0]);
        return u;
    }

    private static UserRepository people() {
        UserRepository users = mock(UserRepository.class);
        when(users.byId(any())).thenCallRealMethod();
        when(users.findAllById(any())).thenAnswer(call -> {
            List<User> found = new ArrayList<>();
            ((Iterable<String>) call.getArgument(0)).forEach(id -> { if (!id.equals("gone")) found.add(user(id)); });
            return found;
        });
        return users;
    }

    @Test
    void thirtyMeetingsTakeOneLookupForGuestsAndOneForNames() {
        UserRepository users = people();
        MeetingRepository meetings = mock(MeetingRepository.class);
        MeetingParticipantRepository guests = mock(MeetingParticipantRepository.class);
        List<Meeting> all = IntStream.range(0, 30).mapToObj(i -> {
            Meeting m = new Meeting("Plan " + i, null, i == 5 ? "gone" : "host", LocalDateTime.now(), 30);
            m.setId("m" + i);
            return m;
        }).toList();
        when(meetings.findAllMeetingsByUser("host")).thenReturn(all);
        MeetingParticipant in = new MeetingParticipant("m3", "guest");
        in.setStatus(MeetingParticipant.ParticipantStatus.JOINED);
        when(guests.findByMeetingIdIn(any())).thenReturn(List.of(in, new MeetingParticipant("m3", "gone")));
        List<MeetingResponse> shown = new MeetingService(meetings, guests, users, null, null).getUserMeetings("host");
        assertEquals(30, shown.size());
        assertEquals("Name host", shown.get(0).getHostName());
        assertNull(shown.get(5).getHostName());
        assertEquals(Arrays.asList("Name guest", null), shown.get(3).getParticipants().stream().map(p -> p.getUserName()).toList());
        assertEquals(1, shown.get(3).getActiveParticipantCount());
        assertTrue(shown.get(4).getParticipants().isEmpty());
        verify(guests, times(1)).findByMeetingIdIn(any());
        verify(users, times(1)).findAllById(any());
        verify(users, never()).findById(any());
    }

    @Test
    void chatsTakeOneLookupForNamesAndLeaveOutDeletedPeople() {
        UserRepository users = people();
        ConversationRepository chats = mock(ConversationRepository.class);
        when(chats.findByParticipantIdsContainingOrderByLastMessageTimeDesc("me")).thenReturn(
                List.of(new Conversation(List.of("me", "a")), new Conversation(List.of("gone", "me")), new Conversation(List.of("b", "me"))));
        ChatService chat = new ChatService();
        ReflectionTestUtils.setField(chat, "conversationRepository", chats);
        ReflectionTestUtils.setField(chat, "userRepository", users);
        assertEquals(2, chat.getConversations("me").size());
        verify(users, times(1)).findAllById(any());
        verify(users, never()).findById(any());
    }

    @Test
    void reviewCyclesAreCountedInOneLookup() {
        ReviewCycleRepository cycles = mock(ReviewCycleRepository.class);
        PerformanceReviewRepository reviews = mock(PerformanceReviewRepository.class);
        UserRepository users = people();
        List<ReviewCycle> all = IntStream.range(0, 4).mapToObj(i -> {
            ReviewCycle c = new ReviewCycle();
            c.setId("c" + i);
            c.setCreatedBy("hr");
            c.setStatus(ReviewCycle.CycleStatus.ACTIVE);
            return c;
        }).toList();
        when(cycles.findAllByOrderByCreatedAtDesc()).thenReturn(all);
        when(reviews.findStatusesByCycleIdIn(List.of("c0", "c1", "c2", "c3"))).thenReturn(List.of(
                review("c1", PerformanceReview.ReviewStatus.SUBMITTED), review("c1", PerformanceReview.ReviewStatus.APPROVED),
                review("c1", PerformanceReview.ReviewStatus.PENDING), review("c2", PerformanceReview.ReviewStatus.APPROVED)));
        var shown = new PerformanceReviewService(cycles, reviews, users, null).getAllCycles();
        assertEquals(List.of("0/0/0", "3/1/1", "1/0/1", "0/0/0"), shown.stream()
                .map(c -> c.getTotalReviews() + "/" + c.getSubmittedReviews() + "/" + c.getApprovedReviews()).toList());
        assertEquals("Name hr", shown.get(0).getCreatedByName());
        verify(users, times(1)).findAllById(any());
        when(reviews.findByCycleId("c1")).thenReturn(List.of(review("c1", PerformanceReview.ReviewStatus.PENDING)));
        when(cycles.findAllById(any())).thenReturn(List.of(all.get(1)));
        assertEquals("Name asha", new PerformanceReviewService(cycles, reviews, users, null).getReviewsByCycle("c1").get(0).getEmployeeName());
    }

    private static PerformanceReview review(String cycle, PerformanceReview.ReviewStatus status) {
        PerformanceReview r = new PerformanceReview();
        r.setCycleId(cycle);
        r.setEmployeeId("asha");
        r.setStatus(status);
        return r;
    }
}
