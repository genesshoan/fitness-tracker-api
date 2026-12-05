package dev.genesshoan.fitnesstrackerapi.workout.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import dev.genesshoan.fitnesstrackerapi.base.AbstractIntegrationTest;
import dev.genesshoan.fitnesstrackerapi.common.domain.SessionStatus;
import dev.genesshoan.fitnesstrackerapi.exercise.domain.ImpactLevel;
import dev.genesshoan.fitnesstrackerapi.routine.domain.Routine;
import dev.genesshoan.fitnesstrackerapi.security.UserDetailsImpl;
import dev.genesshoan.fitnesstrackerapi.testdata.builder.SessionExerciseBuilder;
import dev.genesshoan.fitnesstrackerapi.testdata.builder.SessionSetBuilder;
import dev.genesshoan.fitnesstrackerapi.user.domain.User;
import dev.genesshoan.fitnesstrackerapi.workout.domain.SessionExercise;
import dev.genesshoan.fitnesstrackerapi.workout.domain.SessionSet;
import dev.genesshoan.fitnesstrackerapi.workout.domain.WorkoutSession;
import dev.genesshoan.fitnesstrackerapi.workout.repository.SessionExerciseRepository;
import dev.genesshoan.fitnesstrackerapi.workout.repository.SessionSetRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@DisplayName("Integration Tests - WorkoutSession Controller")
class WorkoutSessionControllerIT extends AbstractIntegrationTest {

    @Autowired
    SessionExerciseRepository sessionExerciseRepository;

    @Autowired
    SessionSetRepository sessionSetRepository;

    private User user;

    @BeforeEach
    void setUp() {
        user = testEntityFactory.createAndPersistUser();
    }

    private RequestPostProcessor asUser(User targetUser) {
        UserDetails userDetails = new UserDetailsImpl(
                targetUser.getId(),
                targetUser.getEmail(),
                targetUser.getEmail(),
                targetUser.getUsername(),
                targetUser.getPasswordHash(),
                targetUser.isEmailVerified(),
                List.of(new SimpleGrantedAuthority(
                        "ROLE_" + targetUser.getRole().name())));
        return SecurityMockMvcRequestPostProcessors.user(userDetails);
    }

    @Nested
    @DisplayName("GET /api/v1/sessions")
    class GetSessions {

        @Test
        @DisplayName("Should return 200 with paginated sessions for authenticated user")
        void shouldReturn200WithPaginatedSessions() throws Exception {
            testEntityFactory.createAndPersistWorkoutSession(user);
            testEntityFactory.createAndPersistWorkoutSession(user);
            testEntityFactory.createAndPersistWorkoutSession(user);

            mockMvc.perform(get("/api/v1/sessions")
                            .param("page", "0")
                            .param("size", "10")
                            .with(asUser(user)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content").isArray())
                    .andExpect(jsonPath("$.content", hasSize(3)))
                    .andExpect(jsonPath("$.totalElements").value(3));
        }

        @Test
        @DisplayName("Should return only the authenticated user's sessions")
        void shouldReturnOnlyAuthenticatedUserSessions() throws Exception {
            User otherUser = testEntityFactory.createAndPersistUser();
            testEntityFactory.createAndPersistWorkoutSession(user);
            testEntityFactory.createAndPersistWorkoutSession(otherUser);
            testEntityFactory.createAndPersistWorkoutSession(otherUser);

            mockMvc.perform(get("/api/v1/sessions")
                            .param("page", "0")
                            .param("size", "10")
                            .with(asUser(user)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(1)))
                    .andExpect(jsonPath("$.totalElements").value(1));
        }

        @Test
        @DisplayName("Should return 401 when no auth")
        void shouldReturn401WhenNoAuth() throws Exception {
            mockMvc.perform(get("/api/v1/sessions")).andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("GET /api/v1/sessions/{sessionId}")
    class GetSessionById {

        private WorkoutSession session;

        @BeforeEach
        void setUp() {
            session = persistSessionWithExercises(user, 2);
        }

        @Test
        @DisplayName("Should return 200 with session details and ordered exercises when user owns it")
        void shouldReturn200WhenUserOwnsSession() throws Exception {
            mockMvc.perform(get("/api/v1/sessions/{sessionId}", session.getId()).with(asUser(user)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(session.getId().toString()))
                    .andExpect(jsonPath("$.status").value(SessionStatus.IN_PROGRESS.name()))
                    .andExpect(jsonPath("$.exercises").isArray())
                    .andExpect(jsonPath("$.exercises", hasSize(2)))
                    .andExpect(jsonPath("$.exercises[0].position").value(1))
                    .andExpect(jsonPath("$.exercises[1].position").value(2));
        }

        @Test
        @DisplayName("Should return 404 when session does not exist")
        void shouldReturn404WhenSessionNotFound() throws Exception {
            mockMvc.perform(get("/api/v1/sessions/{sessionId}", UUID.randomUUID())
                            .with(asUser(user)))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("Should return 404 (not 403) when session belongs to another user")
        void shouldReturn404WhenUserDoesNotOwnSession() throws Exception {
            User otherUser = testEntityFactory.createAndPersistUser();
            WorkoutSession otherSession = testEntityFactory.createAndPersistWorkoutSession(otherUser);

            mockMvc.perform(get("/api/v1/sessions/{sessionId}", otherSession.getId())
                            .with(asUser(user)))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("POST /api/v1/sessions")
    class CreateWorkoutSessionFromScratch {

        @Test
        @DisplayName("Should return 201 and persist a new in-progress session with exercises")
        void shouldReturn201AndPersistSession() throws Exception {
            String body = "{\"status\":\"IN_PROGRESS\",\"startedAt\":\"2025-01-01T10:00:00Z\","
                    + "\"notes\":\"My session notes\",\"exercises\":[]}";

            mockMvc.perform(post("/api/v1/sessions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body)
                            .with(asUser(user)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").exists())
                    .andExpect(jsonPath("$.status").value(SessionStatus.IN_PROGRESS.name()))
                    .andExpect(jsonPath("$.notes").value("My session notes"))
                    .andExpect(jsonPath("$.exercises").isArray());
        }

        @Test
        @DisplayName("Should return 200 when retrieving a session without exercises")
        void shouldReturn200ForSessionWithoutExercises() throws Exception {
            String body = "{\"status\":\"IN_PROGRESS\",\"startedAt\":\"2025-01-01T10:00:00Z\","
                    + "\"notes\":\"Empty session\",\"exercises\":[]}";

            String sessionId = objectMapper
                    .readTree(mockMvc.perform(post("/api/v1/sessions")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content(body)
                                    .with(asUser(user)))
                            .andExpect(status().isCreated())
                            .andReturn()
                            .getResponse()
                            .getContentAsString())
                    .get("id")
                    .asText();

            mockMvc.perform(get("/api/v1/sessions/{sessionId}", sessionId).with(asUser(user)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.notes").value("Empty session"))
                    .andExpect(jsonPath("$.exercises", hasSize(0)));
        }

        @Test
        @DisplayName("Should return 400 when status is missing")
        void shouldReturn400WhenStatusMissing() throws Exception {
            String body = "{\"startedAt\":\"2024-01-01T00:00:00Z\",\"exercises\":[]}";

            mockMvc.perform(post("/api/v1/sessions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body)
                            .with(asUser(user)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("Should return 400 when startedAt is missing")
        void shouldReturn400WhenStartedAtMissing() throws Exception {
            String body = "{\"status\":\"IN_PROGRESS\",\"exercises\":[]}";

            mockMvc.perform(post("/api/v1/sessions")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body)
                            .with(asUser(user)))
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    @DisplayName("POST /api/v1/sessions/from-routine/{routineId}")
    class CreateWorkoutSessionFromRoutine {

        @Test
        @DisplayName("Should return 201 and create session with copies of routine exercises")
        void shouldReturn201AndCreateSessionFromRoutine() throws Exception {
            var exercise1 = testEntityFactory.createAndPersistExerciseWithMuscles(2, ImpactLevel.PRIMARY);
            var exercise2 = testEntityFactory.createAndPersistExerciseWithMuscles(2, ImpactLevel.PRIMARY);
            Routine routine =
                    testEntityFactory.createAndPersistRoutineWithExercises(user, List.of(exercise1, exercise2));

            mockMvc.perform(post("/api/v1/sessions/from-routine/{routineId}", routine.getId())
                            .with(asUser(user)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.id").exists())
                    .andExpect(jsonPath("$.status").value(SessionStatus.IN_PROGRESS.name()))
                    .andExpect(jsonPath("$.exercises", hasSize(2)))
                    .andExpect(jsonPath("$.exercises[0].position").value(1))
                    .andExpect(jsonPath("$.exercises[1].position").value(2))
                    .andExpect(jsonPath("$.exercises[0].exercise.id")
                            .value(exercise1.getId().toString()))
                    .andExpect(jsonPath("$.exercises[1].exercise.id")
                            .value(exercise2.getId().toString()));
        }

        @Test
        @DisplayName("Should return 404 when routine does not exist")
        void shouldReturn404WhenRoutineNotFound() throws Exception {
            mockMvc.perform(post("/api/v1/sessions/from-routine/{routineId}", UUID.randomUUID())
                            .with(asUser(user)))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("Should return 404 when routine belongs to another user")
        void shouldReturn404WhenRoutineBelongsToAnotherUser() throws Exception {
            User otherUser = testEntityFactory.createAndPersistUser();
            Routine otherRoutine = testEntityFactory.createAndPersistRoutine(otherUser);

            mockMvc.perform(post("/api/v1/sessions/from-routine/{routineId}", otherRoutine.getId())
                            .with(asUser(user)))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("PATCH /api/v1/sessions/{sessionId}/notes")
    class UpdateSessionNotes {

        private WorkoutSession session;

        @BeforeEach
        void setUp() {
            session = persistCompletedSession(user);
        }

        @Test
        @DisplayName("Should return 204 and update the notes when session is in progress")
        void shouldReturn204AndUpdateNotes() throws Exception {
            mockMvc.perform(patch("/api/v1/sessions/{sessionId}/notes", session.getId())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"notes\":\"New notes\"}")
                            .with(asUser(user)))
                    .andExpect(status().isNoContent());

            mockMvc.perform(get("/api/v1/sessions/{sessionId}", session.getId()).with(asUser(user)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.notes").value("New notes"));
        }

        @Test
        @DisplayName("Should return 400 when updating notes on a completed session")
        void shouldReturn400WhenSessionIsCompleted() throws Exception {
            mockMvc.perform(patch("/api/v1/sessions/{sessionId}/finish", session.getId())
                            .with(asUser(user)))
                    .andExpect(status().isOk());

            mockMvc.perform(patch("/api/v1/sessions/{sessionId}/notes", session.getId())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"notes\":\"New notes\"}")
                            .with(asUser(user)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("Should return 404 when session does not exist")
        void shouldReturn404WhenSessionNotFound() throws Exception {
            mockMvc.perform(patch("/api/v1/sessions/{sessionId}/notes", UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"notes\":\"New notes\"}")
                            .with(asUser(user)))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("PATCH /api/v1/sessions/{sessionId}/finish")
    class CompleteSession {

        private WorkoutSession session;

        @BeforeEach
        void setUp() {
            session = persistCompletedSession(user);
        }

        @Test
        @DisplayName("Should return 200 and set status to COMPLETED with completedAt")
        @Transactional
        void shouldReturn204AndCompleteSession() throws Exception {
            mockMvc.perform(patch("/api/v1/sessions/{sessionId}/finish", session.getId())
                            .with(asUser(user)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("COMPLETED"))
                    .andExpect(jsonPath("$.completedAt").isNotEmpty());
        }

        @Test
        @DisplayName("Should return 400 when completing a session without completed work")
        void shouldReturn400WhenSessionHasNoCompletedWork() throws Exception {
            WorkoutSession emptySession = testEntityFactory.createAndPersistWorkoutSession(user);

            mockMvc.perform(patch("/api/v1/sessions/{sessionId}/finish", emptySession.getId())
                            .with(asUser(user)))
                    .andExpect(status().isBadRequest());

            mockMvc.perform(get("/api/v1/sessions/{sessionId}", emptySession.getId())
                            .with(asUser(user)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        }

        @Test
        @DisplayName("Should preserve an in-progress session when all its sets are incomplete")
        void shouldPreserveSessionWhenAllSetsAreIncomplete() throws Exception {
            WorkoutSession sessionWithIncompleteWork = persistSessionWithExercises(user, 1);

            mockMvc.perform(patch("/api/v1/sessions/{sessionId}/finish", sessionWithIncompleteWork.getId())
                            .with(asUser(user)))
                    .andExpect(status().isBadRequest());

            mockMvc.perform(get("/api/v1/sessions/{sessionId}", sessionWithIncompleteWork.getId())
                            .with(asUser(user)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("IN_PROGRESS"))
                    .andExpect(jsonPath("$.exercises[0].sets[0].completed").value(false));
        }

        @Test
        @DisplayName("Should return 404 when session does not exist")
        void shouldReturn404WhenSessionNotFound() throws Exception {
            mockMvc.perform(patch("/api/v1/sessions/{sessionId}/finish", UUID.randomUUID())
                            .with(asUser(user)))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("DELETE /api/v1/sessions/{sessionId}")
    class DeleteSession {

        private WorkoutSession session;

        @BeforeEach
        void setUp() {
            session = testEntityFactory.createAndPersistWorkoutSession(user);
        }

        @Test
        @DisplayName("Should return 204 and remove the session")
        void shouldReturn204AndDeleteSession() throws Exception {
            mockMvc.perform(delete("/api/v1/sessions/{sessionId}", session.getId())
                            .with(asUser(user)))
                    .andExpect(status().isNoContent());

            mockMvc.perform(get("/api/v1/sessions/{sessionId}", session.getId()).with(asUser(user)))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("Should return 404 when session does not exist")
        void shouldReturn404WhenSessionNotFound() throws Exception {
            mockMvc.perform(delete("/api/v1/sessions/{sessionId}", UUID.randomUUID())
                            .with(asUser(user)))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("PATCH /api/v1/sessions/{sessionId}/exercises/{sessionExerciseId}/sets/{setId}/complete")
    class MarkSetComplete {

        private WorkoutSession session;
        private SessionExercise sessionExercise;
        private SessionSet sessionSet;

        @BeforeEach
        void setUp() {
            session = persistSessionWithExercises(user, 1);
            sessionExercise = session.getExercises().get(0);
            sessionSet = sessionExercise.getSets().get(0);
        }

        @Test
        @DisplayName("Should return 200 and set the completion state while keeping the metrics")
        void shouldReturn200AndMarkSetComplete() throws Exception {
            mockMvc.perform(patch(
                                    "/api/v1/sessions/{sessionId}/exercises/{exerciseId}/sets/{setId}/complete",
                                    session.getId(),
                                    sessionExercise.getId(),
                                    sessionSet.getId())
                            .with(asUser(user)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(sessionSet.getId().toString()))
                    .andExpect(jsonPath("$.completed").value(true))
                    .andExpect(jsonPath("$.reps").value(sessionSet.getReps()))
                    .andExpect(jsonPath("$.weightKg").value(sessionSet.getWeightKg()));

            mockMvc.perform(get("/api/v1/sessions/{sessionId}", session.getId()).with(asUser(user)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.exercises[0].sets[0].completed").value(true));
        }

        @Test
        @DisplayName("Should return 404 when the incomplete set was removed on completion")
        void shouldReturn400WhenSessionIsCompleted() throws Exception {
            addCompletedSet(sessionExercise);

            mockMvc.perform(patch("/api/v1/sessions/{sessionId}/finish", session.getId())
                            .with(asUser(user)))
                    .andExpect(status().isOk());

            mockMvc.perform(patch(
                                    "/api/v1/sessions/{sessionId}/exercises/{exerciseId}/sets/{setId}/complete",
                                    session.getId(),
                                    sessionExercise.getId(),
                                    sessionSet.getId())
                            .with(asUser(user)))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("Should return 404 when the set does not exist")
        void shouldReturn404WhenSetNotFound() throws Exception {
            mockMvc.perform(patch(
                                    "/api/v1/sessions/{sessionId}/exercises/{exerciseId}/sets/{setId}/complete",
                                    session.getId(),
                                    sessionExercise.getId(),
                                    UUID.randomUUID())
                            .with(asUser(user)))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("PATCH /api/v1/sessions/{sessionId}/exercises/{sessionExerciseId}/sets/{setId}/incomplete")
    class MarkSetIncomplete {

        private WorkoutSession session;
        private SessionExercise sessionExercise;
        private SessionSet sessionSet;

        @BeforeEach
        void setUp() {
            session = persistSessionWithExercises(user, 1);
            sessionExercise = session.getExercises().get(0);
            sessionSet = sessionExercise.getSets().get(0);
        }

        @Test
        @DisplayName("Should return 200 and clear the completion state while keeping the metrics")
        void shouldReturn200AndMarkSetIncomplete() throws Exception {
            sessionSet.setCompleted(true);
            sessionSetRepository.saveAndFlush(sessionSet);

            mockMvc.perform(patch(
                                    "/api/v1/sessions/{sessionId}/exercises/{exerciseId}/sets/{setId}/incomplete",
                                    session.getId(),
                                    sessionExercise.getId(),
                                    sessionSet.getId())
                            .with(asUser(user)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(sessionSet.getId().toString()))
                    .andExpect(jsonPath("$.completed").value(false))
                    .andExpect(jsonPath("$.reps").value(sessionSet.getReps()))
                    .andExpect(jsonPath("$.weightKg").value(sessionSet.getWeightKg()))
                    .andExpect(jsonPath("$.achievements", hasSize(0)));

            mockMvc.perform(get("/api/v1/sessions/{sessionId}", session.getId()).with(asUser(user)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.exercises[0].sets[0].completed").value(false));
        }

        @Test
        @DisplayName("Should return 404 when the incomplete set was removed on completion")
        void shouldReturn400WhenSessionIsCompleted() throws Exception {
            addCompletedSet(sessionExercise);

            mockMvc.perform(patch("/api/v1/sessions/{sessionId}/finish", session.getId())
                            .with(asUser(user)))
                    .andExpect(status().isOk());

            mockMvc.perform(patch(
                                    "/api/v1/sessions/{sessionId}/exercises/{exerciseId}/sets/{setId}/incomplete",
                                    session.getId(),
                                    sessionExercise.getId(),
                                    sessionSet.getId())
                            .with(asUser(user)))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("Should return 404 when the set does not exist")
        void shouldReturn404WhenSetNotFound() throws Exception {
            mockMvc.perform(patch(
                                    "/api/v1/sessions/{sessionId}/exercises/{exerciseId}/sets/{setId}/incomplete",
                                    session.getId(),
                                    sessionExercise.getId(),
                                    UUID.randomUUID())
                            .with(asUser(user)))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("POST /api/v1/sessions/{sessionId}/exercises")
    class AddSessionExercise {

        @Test
        @DisplayName("Should return 201 and add the exercise to a session that has none")
        void shouldReturn201WhenSessionHasNoExercises() throws Exception {
            var exercise = testEntityFactory.createAndPersistExercise();
            WorkoutSession emptySession = testEntityFactory.createAndPersistWorkoutSession(user);

            mockMvc.perform(post("/api/v1/sessions/{sessionId}/exercises", emptySession.getId())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"exerciseId\":\"" + exercise.getId() + "\"}")
                            .with(asUser(user)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.newExercise.id").isNotEmpty())
                    .andExpect(jsonPath("$.newExercise.position").value(1))
                    .andExpect(jsonPath("$.newExercise.exercise.id")
                            .value(exercise.getId().toString()));

            mockMvc.perform(get("/api/v1/sessions/{sessionId}", emptySession.getId())
                            .with(asUser(user)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.exercises", hasSize(1)))
                    .andExpect(jsonPath("$.exercises[0].exercise.id")
                            .value(exercise.getId().toString()));
        }

        @Test
        @DisplayName("Should return 404 when the session does not exist")
        void shouldReturn404WhenSessionNotFound() throws Exception {
            var exercise = testEntityFactory.createAndPersistExercise();

            mockMvc.perform(post("/api/v1/sessions/{sessionId}/exercises", UUID.randomUUID())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"exerciseId\":\"" + exercise.getId() + "\"}")
                            .with(asUser(user)))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("Should return 404 when the session belongs to another user")
        void shouldReturn404WhenSessionBelongsToAnotherUser() throws Exception {
            var exercise = testEntityFactory.createAndPersistExercise();
            User otherUser = testEntityFactory.createAndPersistUser();
            WorkoutSession otherSession = testEntityFactory.createAndPersistWorkoutSession(otherUser);

            mockMvc.perform(post("/api/v1/sessions/{sessionId}/exercises", otherSession.getId())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"exerciseId\":\"" + exercise.getId() + "\"}")
                            .with(asUser(user)))
                    .andExpect(status().isNotFound());
        }
    }

    @Test
    @DisplayName("Should complete the full routine-to-finished-session workflow")
    void shouldCompleteRoutineToFinishedSessionWorkflow() throws Exception {
        var exercise1 = testEntityFactory.createAndPersistExerciseWithMuscles(2, ImpactLevel.PRIMARY);
        var exercise2 = testEntityFactory.createAndPersistExerciseWithMuscles(2, ImpactLevel.PRIMARY);
        Routine routine = testEntityFactory.createAndPersistRoutineWithExercises(user, List.of(exercise1, exercise2));

        JsonNode createdSession =
                objectMapper.readTree(mockMvc.perform(post("/api/v1/sessions/from-routine/{routineId}", routine.getId())
                                .with(asUser(user)))
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.status").value(SessionStatus.IN_PROGRESS.name()))
                        .andExpect(jsonPath("$.exercises", hasSize(2)))
                        .andReturn()
                        .getResponse()
                        .getContentAsString());

        String sessionId = createdSession.get("id").asText();
        String firstExerciseId =
                createdSession.get("exercises").get(0).get("id").asText();
        String firstSetId = createdSession
                .get("exercises")
                .get(0)
                .get("sets")
                .get(0)
                .get("id")
                .asText();
        String secondSetId = createdSession
                .get("exercises")
                .get(0)
                .get("sets")
                .get(1)
                .get("id")
                .asText();
        String completedSetBody = "{\"reps\":12,\"weightKg\":30.0,\"completed\":true}";

        mockMvc.perform(put(
                                "/api/v1/sessions/{sessionId}/exercises/{exerciseId}/sets/{setId}",
                                sessionId,
                                firstExerciseId,
                                firstSetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completedSetBody)
                        .with(asUser(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.reps").value(12));

        mockMvc.perform(put(
                                "/api/v1/sessions/{sessionId}/exercises/{exerciseId}/sets/{setId}",
                                sessionId,
                                firstExerciseId,
                                secondSetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completedSetBody)
                        .with(asUser(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(true));

        mockMvc.perform(patch("/api/v1/sessions/{sessionId}/finish", sessionId).with(asUser(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(SessionStatus.COMPLETED.name()))
                .andExpect(jsonPath("$.completedAt").exists());

        mockMvc.perform(get("/api/v1/sessions/{sessionId}", sessionId).with(asUser(user)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(SessionStatus.COMPLETED.name()))
                .andExpect(jsonPath("$.completedAt").exists())
                .andExpect(jsonPath("$.exercises[0].sets[0].completed").value(true))
                .andExpect(jsonPath("$.exercises[0].sets[1].completed").value(true));

        mockMvc.perform(put(
                                "/api/v1/sessions/{sessionId}/exercises/{exerciseId}/sets/{setId}",
                                sessionId,
                                firstExerciseId,
                                firstSetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(completedSetBody)
                        .with(asUser(user)))
                .andExpect(status().isBadRequest());
    }

    private WorkoutSession persistSessionWithExercises(User owner, int exerciseCount) {
        WorkoutSession session = testEntityFactory.createAndPersistWorkoutSession(owner);
        for (int i = 0; i < exerciseCount; i++) {
            SessionExercise sessionExercise = SessionExerciseBuilder.aSessionExercise(testEntityFactory.faker())
                    .forWorkoutSession(session)
                    .forExercise(testEntityFactory.createAndPersistExercise())
                    .build();
            session.addExerciseAt(sessionExercise, session.getExercises().size() + 1);
            sessionExerciseRepository.saveAndFlush(sessionExercise);
            SessionSet sessionSet = SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                    .forSessionExercise(sessionExercise)
                    .withSetNumber(sessionExercise.getSetCount() + 1)
                    .build();
            sessionExercise.addSet(sessionSet);
            sessionSetRepository.saveAndFlush(sessionSet);
        }
        return session;
    }

    private WorkoutSession persistCompletedSession(User owner) {
        WorkoutSession session = persistSessionWithExercises(owner, 1);
        SessionSet set = session.getExercises().get(0).getSets().get(0);
        set.setCompleted(true);
        sessionSetRepository.saveAndFlush(set);
        return session;
    }

    private SessionSet addCompletedSet(SessionExercise sessionExercise) {
        SessionSet completedSet = SessionSetBuilder.aSessionSet(testEntityFactory.faker())
                .forSessionExercise(sessionExercise)
                .withSetNumber(sessionExercise.getSetCount() + 1)
                .withCompleted(true)
                .build();
        return sessionSetRepository.saveAndFlush(completedSet);
    }
}
