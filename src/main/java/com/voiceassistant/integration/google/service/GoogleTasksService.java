package com.voiceassistant.integration.google.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.voiceassistant.dto.GoogleTasksSyncResultDTO;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.ItemArea;
import com.voiceassistant.model.SyncStatus;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.repository.TodoRepository;
import com.voiceassistant.service.AppUserService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
public class GoogleTasksService {

    private static final String STATUS_COMPLETED = "completed";

    private final OAuth2AuthorizedClientService authorizedClientService;
    private final AppUserService appUserService;
    private final TodoRepository todoRepository;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final String tasksBaseUrl;
    private final String taskUrl;

    public GoogleTasksService(
            OAuth2AuthorizedClientService authorizedClientService,
            AppUserService appUserService,
            TodoRepository todoRepository,
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            @Value("${app.google.tasks-base-url:https://tasks.googleapis.com/tasks/v1}") String tasksBaseUrl) {
        this.authorizedClientService = authorizedClientService;
        this.appUserService = appUserService;
        this.todoRepository = todoRepository;
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        this.tasksBaseUrl = tasksBaseUrl;
        this.taskUrl = tasksBaseUrl + "/lists/{taskListId}/tasks/{taskId}";
    }

    public GoogleTasksSyncResultDTO importCurrentUserTasks() {
        AppUser owner = appUserService.getCurrentUser();
        HttpEntity<Void> requestEntity = authorizedRequest();
        GoogleTasksSyncResultDTO result = new GoogleTasksSyncResultDTO();

        JsonNode taskLists = getJson(tasksBaseUrl + "/users/@me/lists", requestEntity);
        for (JsonNode taskList : taskLists.path("items")) {
            String taskListId = textOrNull(taskList, "id");
            if (taskListId == null) {
                continue;
            }
            importTaskList(owner, taskListId, requestEntity, result);
        }

        return result;
    }

    public boolean hasCurrentUserTasksToken() {
        OAuth2AuthorizedClient authorizedClient = currentAuthorizedClient();
        return authorizedClient != null && authorizedClient.getAccessToken() != null;
    }

    public boolean createTaskIfConnected(TodoItem todoItem) {
        // Checked here, where the text would leave the server, so that no caller can forget it.
        if (todoItem.getArea() == ItemArea.WORK || !hasCurrentUserTasksToken()) {
            return false;
        }

        Map<String, Object> body = taskBody(todoItem);

        try {
            HttpHeaders headers = authorizedHeaders();
            HttpEntity<Map<String, Object>> requestEntity = new HttpEntity<>(body, headers);
            ResponseEntity<String> response = restTemplate.exchange(
                    tasksBaseUrl + "/lists/@default/tasks",
                    HttpMethod.POST,
                    requestEntity,
                    String.class);
            JsonNode created = objectMapper.readTree(response.getBody());
            todoItem.setGoogleTaskListId("@default");
            todoItem.setGoogleTaskId(textOrNull(created, "id"));
            todoItem.setGooglePosition(textOrNull(created, "position"));
            todoItem.setGoogleUpdatedAt(parseOffsetDateTime(textOrNull(created, "updated")));
            todoItem.setSyncStatus(SyncStatus.GOOGLE_TASKS_CREATED.name());
            todoRepository.save(todoItem);
            return true;
        } catch (HttpStatusCodeException e) {
            log.warn("Google Tasks create failed for todo id={} status={}", todoItem.getId(), e.getStatusCode());
            return false;
        } catch (Exception e) {
            log.warn("Google Tasks create failed for todo id={} cause={}", todoItem.getId(), e.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * Changes only the date, so that whatever the user has changed in Google since the last import is kept.
     *
     * @return false if Google still has the old date
     */
    public boolean moveTaskIfLinked(TodoItem todoItem) {
        if (todoItem.getArea() == ItemArea.WORK || todoItem.getGoogleTaskId() == null) {
            return true;
        }

        try {
            HttpHeaders headers = authorizedHeaders();
            // Java's built-in HTTP client can't send PATCH. Google documents this header for such clients.
            headers.set("X-HTTP-Method-Override", "PATCH");
            ResponseEntity<String> response = restTemplate.exchange(
                    taskUrl,
                    HttpMethod.POST,
                    new HttpEntity<>(Map.of("due", formatDueDate(todoItem.getDueDate())), headers),
                    String.class,
                    todoItem.getGoogleTaskListId(),
                    todoItem.getGoogleTaskId());
            OffsetDateTime updated = parseOffsetDateTime(textOrNull(objectMapper.readTree(response.getBody()), "updated"));
            if (updated != null) {
                todoItem.setGoogleUpdatedAt(updated);
            }
            return true;
        } catch (HttpStatusCodeException e) {
            log.warn("Google Tasks move failed for todo id={} status={}", todoItem.getId(), e.getStatusCode());
            return false;
        } catch (Exception e) {
            log.warn("Google Tasks move failed for todo id={} cause={}", todoItem.getId(), e.getClass().getSimpleName());
            return false;
        }
    }

    public boolean updateTaskIfLinked(TodoItem todoItem) {
        if (todoItem.getArea() == ItemArea.WORK
                || todoItem.getGoogleTaskId() == null
                || !hasCurrentUserTasksToken()) {
            return false;
        }

        Map<String, Object> body = taskBody(todoItem);
        body.put("id", todoItem.getGoogleTaskId());
        try {
            restTemplate.exchange(
                    taskUrl,
                    HttpMethod.PUT,
                    new HttpEntity<>(body, authorizedHeaders()),
                    String.class,
                    todoItem.getGoogleTaskListId(),
                    todoItem.getGoogleTaskId());
            return true;
        } catch (HttpStatusCodeException e) {
            log.warn("Google Tasks update failed for todo id={} status={}", todoItem.getId(), e.getStatusCode());
            return false;
        } catch (Exception e) {
            log.warn("Google Tasks update failed for todo id={} cause={}", todoItem.getId(), e.getClass().getSimpleName());
            return false;
        }
    }

    public boolean deleteTaskIfLinked(TodoItem todoItem) {
        if (todoItem.getGoogleTaskId() == null || !hasCurrentUserTasksToken()) {
            return false;
        }

        try {
            HttpEntity<Void> requestEntity = authorizedRequest();
            if (!deleteTask(todoItem.getGoogleTaskListId(), todoItem.getGoogleTaskId(), requestEntity)) {
                // Removed in Google already, or moved to another list where it still holds the text.
                for (JsonNode taskList : getJson(tasksBaseUrl + "/users/@me/lists", requestEntity).path("items")) {
                    deleteTask(textOrNull(taskList, "id"), todoItem.getGoogleTaskId(), requestEntity);
                }
            }
            return true;
        } catch (HttpStatusCodeException e) {
            log.warn("Google Tasks delete failed for todo id={} status={}", todoItem.getId(), e.getStatusCode());
            return false;
        } catch (Exception e) {
            log.warn("Google Tasks delete failed for todo id={} cause={}", todoItem.getId(), e.getClass().getSimpleName());
            return false;
        }
    }

    private boolean deleteTask(String taskListId, String taskId, HttpEntity<Void> requestEntity) {
        try {
            restTemplate.exchange(taskUrl, HttpMethod.DELETE, requestEntity, Void.class, taskListId, taskId);
            return true;
        } catch (HttpClientErrorException.NotFound e) {
            return false;
        }
    }

    private Map<String, Object> taskBody(TodoItem todoItem) {
        String[] descriptionParts = splitDescription(todoItem.getDescription());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", descriptionParts[0]);
        if (!descriptionParts[1].isBlank()) {
            body.put("notes", descriptionParts[1]);
        }
        if (todoItem.getDueDate() != null) {
            body.put("due", formatDueDate(todoItem.getDueDate()));
        }
        body.put("status", todoItem.isCompleted() ? STATUS_COMPLETED : "needsAction");
        return body;
    }

    private static String formatDueDate(LocalDate dueDate) {
        return dueDate.atStartOfDay().atOffset(ZoneOffset.UTC).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    private void importTaskList(
            AppUser owner,
            String taskListId,
            HttpEntity<Void> requestEntity,
            GoogleTasksSyncResultDTO result) {
        String pageToken = null;
        do {
            String url = UriComponentsBuilder
                    .fromHttpUrl(tasksBaseUrl + "/lists/{taskListId}/tasks")
                    .queryParam("showCompleted", true)
                    .queryParam("showDeleted", true)
                    .queryParam("showHidden", true)
                    .queryParamIfPresent("pageToken", java.util.Optional.ofNullable(pageToken))
                    .buildAndExpand(taskListId)
                    .toUriString();

            JsonNode tasks = getJson(url, requestEntity);
            Iterator<JsonNode> iterator = tasks.path("items").elements();
            while (iterator.hasNext()) {
                syncTask(owner, taskListId, iterator.next(), result);
            }
            pageToken = textOrNull(tasks, "nextPageToken");
        } while (pageToken != null);
    }

    private void syncTask(AppUser owner, String taskListId, JsonNode task, GoogleTasksSyncResultDTO result) {
        String taskId = textOrNull(task, "id");
        String title = textOrNull(task, "title");
        String notes = textOrNull(task, "notes");
        if (taskId != null && task.path("deleted").asBoolean(false)) {
            removeDeletedTask(owner, taskId, result);
            return;
        }
        if (taskId == null || title == null || title.isBlank()) {
            result.setSkippedCount(result.getSkippedCount() + 1);
            return;
        }

        boolean completed = STATUS_COMPLETED.equals(textOrNull(task, "status"));
        Optional<TodoItem> match = todoRepository.findByOwnerIdAndGoogleTaskId(owner.getId(), taskId);
        // Tasks finished in Google before they reached the app are history, not new work.
        if (match.isEmpty() && completed) {
            result.setSkippedCount(result.getSkippedCount() + 1);
            return;
        }

        OffsetDateTime updated = parseOffsetDateTime(textOrNull(task, "updated"));
        if (match.isPresent() && isOlderThan(updated, match.get().getGoogleUpdatedAt())) {
            // Read before the todo was moved from the planner while this import was running.
            result.setSkippedCount(result.getSkippedCount() + 1);
            return;
        }

        boolean existing = match.isPresent();
        TodoItem todoItem = match.orElseGet(() -> {
            TodoItem created = new TodoItem();
            created.setOwner(owner);
            created.setGoogleTaskId(taskId);
            return created;
        });
        // Tasks created from the app are stored under the "@default" alias until their first import.
        todoItem.setGoogleTaskListId(taskListId);

        todoItem.setDescription(buildDescription(title, notes));
        todoItem.setDueDate(parseDueDate(textOrNull(task, "due")));
        todoItem.setCompleted(completed);
        todoItem.setGooglePosition(textOrNull(task, "position"));
        todoItem.setGoogleUpdatedAt(updated);
        todoItem.setSyncStatus(SyncStatus.GOOGLE_TASKS_IMPORTED.name());
        todoRepository.save(todoItem);

        if (existing) {
            result.setUpdatedCount(result.getUpdatedCount() + 1);
        } else {
            result.setImportedCount(result.getImportedCount() + 1);
        }
    }

    private static boolean isOlderThan(OffsetDateTime time, OffsetDateTime other) {
        return time != null && other != null && time.isBefore(other);
    }

    private void removeDeletedTask(AppUser owner, String taskId, GoogleTasksSyncResultDTO result) {
        Optional<TodoItem> match = todoRepository.findByOwnerIdAndGoogleTaskId(owner.getId(), taskId);
        if (match.isEmpty()) {
            result.setSkippedCount(result.getSkippedCount() + 1);
            return;
        }
        todoRepository.delete(match.get());
        result.setDeletedCount(result.getDeletedCount() + 1);
    }

    static String buildDescription(String title, String notes) {
        String trimmedTitle = title == null ? "" : title.trim();
        String trimmedNotes = notes == null ? "" : notes.trim();
        if (trimmedNotes.isBlank()) {
            return trimmedTitle;
        }
        return trimmedTitle + "\n" + trimmedNotes;
    }

    private JsonNode getJson(String url, HttpEntity<Void> requestEntity) {
        try {
            ResponseEntity<String> response = restTemplate.exchange(url, HttpMethod.GET, requestEntity, String.class);
            return objectMapper.readTree(response.getBody());
        } catch (HttpStatusCodeException e) {
            throw new IllegalStateException("Google Tasks API error: " + e.getStatusCode() + " " + e.getResponseBodyAsString(), e);
        } catch (Exception e) {
            throw new IllegalStateException("Could not import Google Tasks", e);
        }
    }

    private HttpEntity<Void> authorizedRequest() {
        return new HttpEntity<>(authorizedHeaders());
    }

    private HttpHeaders authorizedHeaders() {
        OAuth2AuthorizedClient authorizedClient = currentAuthorizedClient();
        if (authorizedClient == null || authorizedClient.getAccessToken() == null) {
            throw new IllegalStateException("Google Tasks is not connected for current user");
        }
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(authorizedClient.getAccessToken().getTokenValue());
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    private OAuth2AuthorizedClient currentAuthorizedClient() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof OAuth2AuthenticationToken oauthToken)) {
            return null;
        }
        return authorizedClientService.loadAuthorizedClient(
                oauthToken.getAuthorizedClientRegistrationId(),
                oauthToken.getName());
    }

    private String textOrNull(JsonNode node, String fieldName) {
        JsonNode value = node.path(fieldName);
        if (value.isMissingNode() || value.isNull()) {
            return null;
        }
        return value.asText();
    }

    private LocalDate parseDueDate(String due) {
        if (due == null || due.length() < 10) {
            return null;
        }
        return LocalDate.parse(due.substring(0, 10));
    }

    private OffsetDateTime parseOffsetDateTime(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return OffsetDateTime.parse(value);
    }

    private String[] splitDescription(String description) {
        String trimmed = description == null ? "" : description.trim();
        if (trimmed.isBlank()) {
            return new String[]{"Ny uppgift", ""};
        }
        String[] lines = trimmed.split("\\R", 2);
        return new String[]{lines[0], lines.length > 1 ? lines[1].trim() : ""};
    }
}
