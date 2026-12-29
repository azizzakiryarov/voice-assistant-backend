package com.voiceassistant.integration.google.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.voiceassistant.dto.GoogleTasksSyncResultDTO;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.ItemArea;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.repository.TodoRepository;
import com.voiceassistant.service.AppUserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.HttpStatus.NO_CONTENT;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GoogleTasksServiceTest {

    private static final String BASE_URL = "https://tasks.googleapis.com/tasks/v1";
    private static final String LISTS_RESPONSE = "{\"items\":[{\"id\":\"real-list\"}]}";
    private static final String TASKS_URL = BASE_URL
            + "/lists/real-list/tasks?showCompleted=true&showDeleted=true&showHidden=true";

    private TodoRepository todoRepository;
    private MockRestServiceServer google;
    private GoogleTasksService service;
    private AppUser owner;

    @BeforeEach
    void setUp() {
        todoRepository = mock(TodoRepository.class);
        when(todoRepository.save(any(TodoItem.class))).thenAnswer(invocation -> invocation.getArgument(0));

        owner = new AppUser();
        owner.setId(5L);
        AppUserService appUserService = mock(AppUserService.class);
        when(appUserService.getCurrentUser()).thenReturn(owner);

        OAuth2AuthenticationToken authentication = mock(OAuth2AuthenticationToken.class);
        when(authentication.getAuthorizedClientRegistrationId()).thenReturn("google");
        when(authentication.getName()).thenReturn("user");
        SecurityContextHolder.getContext().setAuthentication(authentication);

        OAuth2AuthorizedClient authorizedClient = mock(OAuth2AuthorizedClient.class);
        when(authorizedClient.getAccessToken()).thenReturn(new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER, "token", Instant.now(), Instant.now().plusSeconds(3600)));
        OAuth2AuthorizedClientService authorizedClientService = mock(OAuth2AuthorizedClientService.class);
        when(authorizedClientService.loadAuthorizedClient("google", "user")).thenReturn(authorizedClient);

        RestTemplate restTemplate = new RestTemplate();
        google = MockRestServiceServer.createServer(restTemplate);
        service = new GoogleTasksService(
                authorizedClientService, appUserService, todoRepository, restTemplate, new ObjectMapper(), BASE_URL);
    }

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void buildDescriptionIncludesGoogleTaskNotesBelowTitle() {
        String description = GoogleTasksService.buildDescription(
                "Book dentist",
                "Call before lunch and ask about next week"
        );

        assertThat(description).isEqualTo("Book dentist\nCall before lunch and ask about next week");
    }

    @Test
    void buildDescriptionUsesOnlyTitleWhenGoogleTaskNotesAreBlank() {
        String description = GoogleTasksService.buildDescription("Book dentist", "   ");

        assertThat(description).isEqualTo("Book dentist");
    }

    @Test
    void importSkipsCompletedTaskThatIsNotAlreadyInTheApp() {
        expectImportOf("{\"id\":\"old-task\",\"title\":\"Gammal\",\"status\":\"completed\"}");
        when(todoRepository.findByOwnerIdAndGoogleTaskId(5L, "old-task")).thenReturn(Optional.empty());

        GoogleTasksSyncResultDTO result = service.importCurrentUserTasks();

        assertThat(result.getImportedCount()).isZero();
        assertThat(result.getSkippedCount()).isEqualTo(1);
        verify(todoRepository, never()).save(any(TodoItem.class));
    }

    @Test
    void importStillAddsOpenTaskCreatedInGoogle() {
        expectImportOf("{\"id\":\"new-task\",\"title\":\"Ny\",\"status\":\"needsAction\"}");
        when(todoRepository.findByOwnerIdAndGoogleTaskId(5L, "new-task")).thenReturn(Optional.empty());

        GoogleTasksSyncResultDTO result = service.importCurrentUserTasks();

        assertThat(result.getImportedCount()).isEqualTo(1);
        verify(todoRepository).save(any(TodoItem.class));
    }

    @Test
    void importMarksExistingTaskCompletedWhenItWasCompletedInGoogle() {
        TodoItem existing = todo(7L, "task-1", "real-list");
        expectImportOf("{\"id\":\"task-1\",\"title\":\"Klar\",\"status\":\"completed\"}");
        when(todoRepository.findByOwnerIdAndGoogleTaskId(5L, "task-1")).thenReturn(Optional.of(existing));

        GoogleTasksSyncResultDTO result = service.importCurrentUserTasks();

        assertThat(result.getUpdatedCount()).isEqualTo(1);
        assertThat(existing.isCompleted()).isTrue();
    }

    @Test
    void importRecognisesTaskCreatedFromTheAppUnderDefaultList() {
        TodoItem createdFromApp = todo(7L, "task-1", "@default");
        expectImportOf("{\"id\":\"task-1\",\"title\":\"Från appen\",\"status\":\"needsAction\"}");
        when(todoRepository.findByOwnerIdAndGoogleTaskId(5L, "task-1")).thenReturn(Optional.of(createdFromApp));

        GoogleTasksSyncResultDTO result = service.importCurrentUserTasks();

        assertThat(result.getImportedCount()).isZero();
        assertThat(result.getUpdatedCount()).isEqualTo(1);
        assertThat(createdFromApp.getGoogleTaskListId()).isEqualTo("real-list");
    }

    @Test
    void importRemovesLocalTodoWhenTaskWasDeletedInGoogle() {
        TodoItem existing = todo(7L, "task-1", "real-list");
        expectImportOf("{\"id\":\"task-1\",\"title\":\"Borta\",\"deleted\":true}");
        when(todoRepository.findByOwnerIdAndGoogleTaskId(5L, "task-1")).thenReturn(Optional.of(existing));

        GoogleTasksSyncResultDTO result = service.importCurrentUserTasks();

        assertThat(result.getDeletedCount()).isEqualTo(1);
        verify(todoRepository).delete(existing);
    }

    @Test
    void importIgnoresDeletedTaskThatIsNotInTheApp() {
        expectImportOf("{\"id\":\"task-1\",\"title\":\"Borta\",\"deleted\":true}");
        when(todoRepository.findByOwnerIdAndGoogleTaskId(5L, "task-1")).thenReturn(Optional.empty());

        GoogleTasksSyncResultDTO result = service.importCurrentUserTasks();

        assertThat(result.getDeletedCount()).isZero();
        assertThat(result.getSkippedCount()).isEqualTo(1);
        verify(todoRepository, never()).save(any(TodoItem.class));
    }

    @Test
    void updateSendsCompletedStatusToTheLinkedTask() {
        TodoItem todo = todo(7L, "task-1", "real-list");
        todo.setCompleted(true);
        google.expect(requestTo(BASE_URL + "/lists/real-list/tasks/task-1"))
                .andExpect(method(HttpMethod.PUT))
                .andExpect(jsonPath("$.id").value("task-1"))
                .andExpect(jsonPath("$.title").value("Uppgift"))
                .andExpect(jsonPath("$.status").value("completed"))
                .andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThat(service.updateTaskIfLinked(todo)).isTrue();
        google.verify();
    }

    @Test
    void updateSkipsLocalTodoWithoutGoogleTask() {
        assertThat(service.updateTaskIfLinked(todo(7L, null, null))).isFalse();
        google.verify();
    }

    @Test
    void updateReturnsFalseWhenGoogleFails() {
        google.expect(requestTo(BASE_URL + "/lists/real-list/tasks/task-1"))
                .andRespond(withStatus(INTERNAL_SERVER_ERROR));

        assertThat(service.updateTaskIfLinked(todo(7L, "task-1", "real-list"))).isFalse();
    }

    @Test
    void moveSendsOnlyTheDateAndRemembersWhenGoogleChangedTheTask() {
        TodoItem todo = todo(7L, "task-1", "real-list");
        todo.setDueDate(LocalDate.of(2027, 3, 4));
        google.expect(requestTo(BASE_URL + "/lists/real-list/tasks/task-1"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-HTTP-Method-Override", "PATCH"))
                .andExpect(content().json("{\"due\":\"2027-03-04T00:00:00Z\"}", true))
                .andRespond(withSuccess("{\"updated\":\"2027-03-04T08:00:00.000Z\"}", MediaType.APPLICATION_JSON));

        assertThat(service.moveTaskIfLinked(todo)).isTrue();
        assertThat(todo.getGoogleUpdatedAt()).isEqualTo(OffsetDateTime.parse("2027-03-04T08:00:00Z"));
        google.verify();
    }

    @Test
    void moveSaysWhenGoogleStillHasTheOldDate() {
        TodoItem todo = todo(7L, "task-1", "real-list");
        todo.setDueDate(LocalDate.of(2027, 3, 4));
        google.expect(requestTo(BASE_URL + "/lists/real-list/tasks/task-1"))
                .andRespond(withStatus(INTERNAL_SERVER_ERROR));

        assertThat(service.moveTaskIfLinked(todo)).isFalse();
    }

    @Test
    void moveHasNothingToDoForWorkAndForTodosThatAreOnlyInThePlanner() {
        TodoItem work = todo(7L, "task-1", "real-list");
        work.setArea(ItemArea.WORK);

        // The mock server fails on any request, since none is expected.
        assertThat(service.moveTaskIfLinked(work)).isTrue();
        assertThat(service.moveTaskIfLinked(todo(8L, null, null))).isTrue();
        google.verify();
    }

    @Test
    void importSkipsWhatGoogleSaidBeforeTheTodoWasMoved() {
        TodoItem moved = todo(7L, "task-1", "real-list");
        moved.setDueDate(LocalDate.of(2027, 3, 4));
        moved.setPriority(1);
        moved.setGoogleUpdatedAt(OffsetDateTime.parse("2027-03-04T08:00:00Z"));
        expectImportOf("{\"id\":\"task-1\",\"title\":\"Uppgift\",\"due\":\"2027-03-01T00:00:00.000Z\","
                + "\"updated\":\"2027-03-04T07:59:59.000Z\"}");
        when(todoRepository.findByOwnerIdAndGoogleTaskId(5L, "task-1")).thenReturn(Optional.of(moved));

        GoogleTasksSyncResultDTO result = service.importCurrentUserTasks();

        assertThat(result.getSkippedCount()).isEqualTo(1);
        assertThat(moved.getDueDate()).isEqualTo(LocalDate.of(2027, 3, 4));
        assertThat(moved.getPriority()).isEqualTo(1);
    }

    @Test
    void deleteRemovesTheLinkedTask() {
        google.expect(requestTo(BASE_URL + "/lists/real-list/tasks/task-1"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withStatus(NO_CONTENT));

        assertThat(service.deleteTaskIfLinked(todo(7L, "task-1", "real-list"))).isTrue();
        google.verify();
    }

    @Test
    void deleteTreatsAlreadyRemovedTaskAsDone() {
        google.expect(requestTo(BASE_URL + "/lists/real-list/tasks/task-1"))
                .andRespond(withStatus(NOT_FOUND));
        expectListsAndDelete("real-list", NOT_FOUND);

        assertThat(service.deleteTaskIfLinked(todo(7L, "task-1", "real-list"))).isTrue();
        google.verify();
    }

    @Test
    void deleteFindsTaskThatTheUserMovedToAnotherList() {
        google.expect(requestTo(BASE_URL + "/lists/old-list/tasks/task-1"))
                .andRespond(withStatus(NOT_FOUND));
        expectListsAndDelete("real-list", NO_CONTENT);

        assertThat(service.deleteTaskIfLinked(todo(7L, "task-1", "old-list"))).isTrue();
        google.verify();
    }

    @Test
    void deleteFailsWhenTheOtherListsCannotBeChecked() {
        google.expect(requestTo(BASE_URL + "/lists/old-list/tasks/task-1"))
                .andRespond(withStatus(NOT_FOUND));
        google.expect(requestTo(BASE_URL + "/users/@me/lists"))
                .andRespond(withStatus(INTERNAL_SERVER_ERROR));

        assertThat(service.deleteTaskIfLinked(todo(7L, "task-1", "old-list"))).isFalse();
    }

    private void expectListsAndDelete(String listId, HttpStatus status) {
        google.expect(requestTo(BASE_URL + "/users/@me/lists"))
                .andRespond(withSuccess(LISTS_RESPONSE, MediaType.APPLICATION_JSON));
        google.expect(requestTo(BASE_URL + "/lists/" + listId + "/tasks/task-1"))
                .andExpect(method(HttpMethod.DELETE))
                .andRespond(withStatus(status));
    }

    private void expectImportOf(String task) {
        google.expect(requestTo(BASE_URL + "/users/@me/lists"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(LISTS_RESPONSE, MediaType.APPLICATION_JSON));
        google.expect(requestTo(TASKS_URL))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("{\"items\":[" + task + "]}", MediaType.APPLICATION_JSON));
    }

    private TodoItem todo(Long id, String googleTaskId, String googleTaskListId) {
        TodoItem todo = new TodoItem();
        todo.setId(id);
        todo.setOwner(owner);
        todo.setDescription("Uppgift");
        todo.setGoogleTaskId(googleTaskId);
        todo.setGoogleTaskListId(googleTaskListId);
        return todo;
    }

    @Test
    void workTodoNeverReachesGoogle() {
        TodoItem work = todo(7L, "task-1", "real-list");
        work.setArea(ItemArea.WORK);

        // The mock server fails on any request, since none is expected.
        assertThat(service.createTaskIfConnected(work)).isFalse();
        assertThat(service.updateTaskIfLinked(work)).isFalse();
        google.verify();
    }
}
