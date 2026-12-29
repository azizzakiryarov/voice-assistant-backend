package com.voiceassistant.service;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.voiceassistant.config.AppTimeZone;
import com.voiceassistant.dto.MeetingRequestDTO;
import com.voiceassistant.dto.MeetingResponseDTO;
import com.voiceassistant.dto.TodoItemRequestDTO;
import com.voiceassistant.dto.TodoItemResponseDTO;
import com.voiceassistant.dto.VoiceCommandApprovalRequestDTO;
import com.voiceassistant.dto.VoiceCommandApprovalResponseDTO;
import com.voiceassistant.dto.VoiceCommandPreviewDTO;
import com.voiceassistant.dto.VoiceCommandType;
import com.voiceassistant.exception.WorkCalendarNotFoundException;
import com.voiceassistant.integration.google.service.GoogleCalendarService;
import com.voiceassistant.integration.google.service.GoogleTasksService;
import com.voiceassistant.model.AppUser;
import com.voiceassistant.model.ItemArea;
import com.voiceassistant.model.Meeting;
import com.voiceassistant.model.Participants;
import com.voiceassistant.model.TodoItem;
import com.voiceassistant.repository.MeetingRepository;
import com.voiceassistant.repository.TodoRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.slf4j.LoggerFactory;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.io.IOException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CommandProcessorServiceTest {

    private OpenAIService openAIService;
    private GoogleCalendarService googleCalendarService;
    private GoogleTasksService googleTasksService;
    private TodoRepository todoRepository;
    private MeetingRepository meetingRepository;
    private AppUserService appUserService;
    private CommandProcessorService commandProcessorService;
    private AppUser currentUser;

    @BeforeEach
    void setUp() {
        openAIService = mock(OpenAIService.class);
        googleCalendarService = mock(GoogleCalendarService.class);
        googleTasksService = mock(GoogleTasksService.class);
        todoRepository = mock(TodoRepository.class);
        meetingRepository = mock(MeetingRepository.class);
        appUserService = mock(AppUserService.class);
        currentUser = new AppUser();
        currentUser.setId(5L);
        currentUser.setEmail("aziz@example.com");
        currentUser.setGoogleSubject("google-subject");
        when(appUserService.getCurrentUser()).thenReturn(currentUser);
        commandProcessorService = new CommandProcessorService(
                openAIService,
                googleCalendarService,
                googleTasksService,
                todoRepository,
                meetingRepository,
                appUserService);
    }

    @Test
    void processCommandReturnsSavedTodoItemAsJsonBody() {
        String command = "Lägg till att köpa mjölk imorgon";
        LocalDate dueDate = LocalDate.now(AppTimeZone.DEFAULT).plusDays(1);

        TodoItem analyzedTodoItem = new TodoItem();
        analyzedTodoItem.setDescription("köpa mjölk");

        TodoItem savedTodoItem = new TodoItem();
        savedTodoItem.setId(42L);
        savedTodoItem.setDescription("köpa mjölk");
        savedTodoItem.setDueDate(dueDate);

        when(openAIService.analyzeCommand(command)).thenReturn(analyzedTodoItem);
        when(todoRepository.save(analyzedTodoItem)).thenReturn(savedTodoItem);

        ResponseEntity<Object> response = commandProcessorService.processCommand(command, dueDate, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(savedTodoItem);
        verify(todoRepository).save(analyzedTodoItem);
        assertThat(analyzedTodoItem.getDueDate()).isEqualTo(dueDate);
        assertThat(analyzedTodoItem.getOwner()).isSameAs(currentUser);
    }

    @Test
    void theModelCanNotPointOutASavedTodoOrGiveItAPriority() {
        TodoItem analyzed = new TodoItem();
        analyzed.setId(7L);
        analyzed.setDescription("köpa mjölk");
        analyzed.setPriority(1);
        when(openAIService.analyzeCommand("köp mjölk")).thenReturn(analyzed);

        commandProcessorService.processCommand("köp mjölk", null, null);

        verify(todoRepository).save(analyzed);
        assertThat(analyzed.getId()).isNull();
        assertThat(analyzed.getPriority()).isNull();
    }

    @Test
    void theModelCanNotPointOutASavedMeetingOrParticipant() {
        Meeting analyzed = new Meeting();
        analyzed.setId(7L);
        analyzed.setTitle("Möte");
        analyzed.setStartTimestamp(LocalDateTime.of(2027, 3, 4, 10, 0));
        analyzed.setEndTimestamp(LocalDateTime.of(2027, 3, 4, 11, 0));
        analyzed.setParticipants(List.of(new Participants(9L, "anna@example.com", "Anna")));
        when(openAIService.analyzeCommand("möte med Anna")).thenReturn(analyzed);

        commandProcessorService.processCommand("möte med Anna", null, null);

        verify(meetingRepository).save(analyzed);
        assertThat(analyzed.getId()).isNull();
        assertThat(analyzed.getParticipants().get(0).getId()).isNull();
    }

    @Test
    void aCommandThatTheModelCallsWorkTellsGoogleOnlyTheTime() throws IOException {
        Meeting analyzed = workMeeting(LocalDateTime.of(2027, 3, 4, 10, 0), LocalDateTime.of(2027, 3, 4, 11, 0));
        when(openAIService.analyzeCommand("lönesamtal med Anna")).thenReturn(analyzed);

        commandProcessorService.processCommand("lönesamtal med Anna", null, null);

        verify(googleCalendarService).createWorkBlock(analyzed.getStartTimestamp(), analyzed.getEndTimestamp(), false);
        verify(googleCalendarService, never()).createEvent(any());
    }

    @Test
    void anEventIdThatCanNotBeSavedDoesNotMakeTheUserApproveTwice() throws IOException {
        when(meetingRepository.save(any(Meeting.class)))
                .thenAnswer(invocation -> invocation.getArgument(0))
                .thenThrow(new QueryTimeoutException("database is slow"));

        assertThat(approve(workMeeting()).isGoogleSynced()).isTrue();
    }

    private static Meeting workMeeting(LocalDateTime start, LocalDateTime end) {
        Meeting meeting = new Meeting();
        meeting.setTitle("Lönesamtal");
        meeting.setStartTimestamp(start);
        meeting.setEndTimestamp(end);
        meeting.setParticipants(List.of(new Participants(null, "anna@example.com", "Anna")));
        meeting.setArea(ItemArea.WORK);
        return meeting;
    }

    @Test
    void processCommandSetsTodayAsDueDateWhenTodoHasNoDate() {
        String command = "Lägg till att köpa mjölk";

        TodoItem analyzedTodoItem = new TodoItem();
        analyzedTodoItem.setDescription("köpa mjölk");

        TodoItem savedTodoItem = new TodoItem();
        savedTodoItem.setId(42L);
        savedTodoItem.setDescription("köpa mjölk");
        savedTodoItem.setDueDate(LocalDate.now(AppTimeZone.DEFAULT));

        when(openAIService.analyzeCommand(command)).thenReturn(analyzedTodoItem);
        when(todoRepository.save(analyzedTodoItem)).thenReturn(savedTodoItem);

        ResponseEntity<Object> response = commandProcessorService.processCommand(command, null, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isSameAs(savedTodoItem);
        assertThat(analyzedTodoItem.getDueDate()).isEqualTo(LocalDate.now(AppTimeZone.DEFAULT));
        assertThat(analyzedTodoItem.getOwner()).isSameAs(currentUser);
    }

    @Test
    void processCommandReturnsJsonErrorWhenAiCannotClassifyCommand() {
        String command = "Planera något";
        when(openAIService.analyzeCommand(command)).thenReturn(null);

        ResponseEntity<Object> response = commandProcessorService.processCommand(command, null, null);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody()).isEqualTo(Map.of("message", "Unknown command type"));
        verify(todoRepository, never()).save(org.mockito.ArgumentMatchers.any());
        verify(meetingRepository, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void previewCommandBuildsMeetingReviewWhenAiReturnsUnknownForSwedishCalendarSpeech() {
        String transcription = "jag har ett möte nästa tisdag klockan 10 noll jag ska tunna rotor det blir omgjort och skapa ett händelse i gmail";
        VoiceCommandPreviewDTO unknownPreview = new VoiceCommandPreviewDTO();
        unknownPreview.setType(VoiceCommandType.UNKNOWN);
        unknownPreview.setMessage("Kunde inte tolka kommandot");

        when(openAIService.analyzeVoiceCommand(transcription)).thenReturn(unknownPreview);

        VoiceCommandPreviewDTO preview = commandProcessorService.previewCommand(transcription);

        LocalDate expectedDate = LocalDate.now(AppTimeZone.DEFAULT)
                .with(TemporalAdjusters.next(DayOfWeek.TUESDAY));

        assertThat(preview.getType()).isEqualTo(VoiceCommandType.MEETING);
        assertThat(preview.getTranscription()).isEqualTo(transcription);
        assertThat(preview.getMeeting()).isNotNull();
        assertThat(preview.getMeeting().getTitle()).isEqualTo("Möte");
        assertThat(preview.getMeeting().getStartTimestamp()).isEqualTo(expectedDate.atTime(10, 0));
        assertThat(preview.getMeeting().getEndTimestamp()).isEqualTo(expectedDate.atTime(11, 0));
        assertThat(preview.getMeeting().getParticipants()).hasSize(1);
    }

    @Test
    void previewCommandUnderstandsTwoWordSwedishToday() {
        String transcription = "jag har ett möte i dag klockan 14";
        VoiceCommandPreviewDTO unknownPreview = new VoiceCommandPreviewDTO();
        unknownPreview.setType(VoiceCommandType.UNKNOWN);
        when(openAIService.analyzeVoiceCommand(transcription)).thenReturn(unknownPreview);

        VoiceCommandPreviewDTO preview = commandProcessorService.previewCommand(transcription);

        assertThat(preview.getType()).isEqualTo(VoiceCommandType.MEETING);
        assertThat(preview.getMeeting().getStartTimestamp())
                .isEqualTo(LocalDate.now(AppTimeZone.DEFAULT).atTime(14, 0));
    }

    @Test
    void previewCommandKeepsUnknownPreviewWhenSpokenDateDoesNotExist() {
        String transcription = "создай митинг 31 февраля 2027 года с 10 00 до 11 00";
        VoiceCommandPreviewDTO unknownPreview = new VoiceCommandPreviewDTO();
        unknownPreview.setType(VoiceCommandType.UNKNOWN);
        when(openAIService.analyzeVoiceCommand(transcription)).thenReturn(unknownPreview);

        VoiceCommandPreviewDTO preview = commandProcessorService.previewCommand(transcription);

        assertThat(preview.getType()).isEqualTo(VoiceCommandType.UNKNOWN);
        assertThat(preview.getMeeting()).isNull();
    }

    @Test
    void previewCommandBuildsMeetingReviewWhenAiReturnsUnknownForRussianCalendarSpeech() {
        String transcription = "создай мете или митинг на следующей неделе во вторник получается 23 июня 2026 года с 10 00 до 12 00 тонировка машины";
        VoiceCommandPreviewDTO unknownPreview = new VoiceCommandPreviewDTO();
        unknownPreview.setType(VoiceCommandType.UNKNOWN);
        unknownPreview.setMessage("Kunde inte tolka kommandot");

        when(openAIService.analyzeVoiceCommand(transcription)).thenReturn(unknownPreview);

        VoiceCommandPreviewDTO preview = commandProcessorService.previewCommand(transcription);

        assertThat(preview.getType()).isEqualTo(VoiceCommandType.MEETING);
        assertThat(preview.getTranscription()).isEqualTo(transcription);
        assertThat(preview.getMeeting()).isNotNull();
        assertThat(preview.getMeeting().getTitle()).isEqualTo("Тонировка машины");
        assertThat(preview.getMeeting().getStartTimestamp()).isEqualTo(LocalDateTime.of(2026, 6, 23, 10, 0));
        assertThat(preview.getMeeting().getEndTimestamp()).isEqualTo(LocalDateTime.of(2026, 6, 23, 12, 0));
        assertThat(preview.getMeeting().getParticipants()).hasSize(1);
    }

    @Test
    void approveMeetingSavesMeetingEvenWhenGoogleCalendarSyncFails() throws IOException {
        Participants participant = new Participants();
        participant.setName("Peter Andersson");

        MeetingRequestDTO meetingRequest = new MeetingRequestDTO();
        meetingRequest.setTitle("Möte med Peter Andersson");
        meetingRequest.setStartTimestamp(LocalDateTime.of(2026, 6, 13, 10, 0));
        meetingRequest.setEndTimestamp(LocalDateTime.of(2026, 6, 13, 11, 0));
        meetingRequest.setParticipants(List.of(participant));

        VoiceCommandApprovalRequestDTO request = new VoiceCommandApprovalRequestDTO();
        request.setType(VoiceCommandType.MEETING);
        request.setMeeting(meetingRequest);

        Meeting savedMeeting = new Meeting();
        savedMeeting.setId(99L);
        savedMeeting.setTitle(meetingRequest.getTitle());
        savedMeeting.setStartTimestamp(meetingRequest.getStartTimestamp());
        savedMeeting.setEndTimestamp(meetingRequest.getEndTimestamp());
        savedMeeting.setParticipants(meetingRequest.getParticipants());

        when(meetingRepository.save(any(Meeting.class))).thenReturn(savedMeeting);
        doThrow(new IOException("Google unavailable")).when(googleCalendarService).createEvent(any());

        Logger logger = (Logger) LoggerFactory.getLogger(CommandProcessorService.class);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        ResponseEntity<Object> response;
        try {
            response = commandProcessorService.approveCommand(request);
        } finally {
            logger.detachAppender(appender);
        }

        assertThat(appender.list)
                .filteredOn(event -> event.getLevel() == Level.WARN)
                .extracting(ILoggingEvent::getFormattedMessage)
                .singleElement()
                .satisfies(message -> {
                    assertThat(message).contains("id=99", "IOException");
                    assertThat(message).doesNotContain("Peter Andersson");
                });
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).isInstanceOf(VoiceCommandApprovalResponseDTO.class);
        VoiceCommandApprovalResponseDTO body = (VoiceCommandApprovalResponseDTO) response.getBody();
        assertThat(body.getType()).isEqualTo(VoiceCommandType.MEETING);
        assertThat(body.isGoogleSynced()).isFalse();
        assertThat(body.getSaved()).isInstanceOf(MeetingResponseDTO.class);
        assertThat(((MeetingResponseDTO) body.getSaved()).getId()).isEqualTo(99L);
        verify(meetingRepository).save(any(Meeting.class));
    }

    @Test
    void approveTodoReturnsDtoInsteadOfEntity() {
        TodoItemRequestDTO todoRequest = new TodoItemRequestDTO();
        todoRequest.setDescription("Köp mjölk");

        VoiceCommandApprovalRequestDTO request = new VoiceCommandApprovalRequestDTO();
        request.setType(VoiceCommandType.TODO);
        request.setTodo(todoRequest);

        when(todoRepository.save(any(TodoItem.class))).thenAnswer(invocation -> {
            TodoItem saved = invocation.getArgument(0);
            saved.setId(7L);
            return saved;
        });

        ResponseEntity<Object> response = commandProcessorService.approveCommand(request);

        VoiceCommandApprovalResponseDTO body = (VoiceCommandApprovalResponseDTO) response.getBody();
        assertThat(body.getSaved()).isInstanceOf(TodoItemResponseDTO.class);
        TodoItemResponseDTO saved = (TodoItemResponseDTO) body.getSaved();
        assertThat(saved.getId()).isEqualTo(7L);
        assertThat(saved.getDescription()).isEqualTo("Köp mjölk");
        assertThat(saved.getSyncStatus()).isEqualTo("LOCAL");
    }

    @Test
    void approveTodoCreatesTaskInGoogle() {
        TodoItemRequestDTO todoRequest = new TodoItemRequestDTO();
        todoRequest.setDescription("Köp mjölk");
        VoiceCommandApprovalRequestDTO request = new VoiceCommandApprovalRequestDTO();
        request.setType(VoiceCommandType.TODO);
        request.setTodo(todoRequest);
        when(todoRepository.save(any(TodoItem.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(googleTasksService.createTaskIfConnected(any(TodoItem.class))).thenReturn(true);

        ResponseEntity<Object> response = commandProcessorService.approveCommand(request);

        VoiceCommandApprovalResponseDTO body = (VoiceCommandApprovalResponseDTO) response.getBody();
        assertThat(body.isGoogleSynced()).isTrue();
        assertThat(body.getGoogleService()).isEqualTo("GOOGLE_TASKS");
    }

    @Test
    void previewCommandUnderstandsSwedishCalendarDateAndTimeWithoutKlockan() {
        String transcription = "boka ett möte med anna antonsson at test.com den 11 november 10.00 på morgonen angående lönesamtal";
        VoiceCommandPreviewDTO unknownPreview = new VoiceCommandPreviewDTO();
        unknownPreview.setType(VoiceCommandType.UNKNOWN);
        when(openAIService.analyzeVoiceCommand(transcription)).thenReturn(unknownPreview);

        VoiceCommandPreviewDTO preview = commandProcessorService.previewCommand(transcription);

        LocalDate today = LocalDate.now(AppTimeZone.DEFAULT);
        LocalDate expectedDate = LocalDate.of(today.getYear(), 11, 11);
        if (expectedDate.isBefore(today)) {
            expectedDate = expectedDate.plusYears(1);
        }
        assertThat(preview.getType()).isEqualTo(VoiceCommandType.MEETING);
        assertThat(preview.getMeeting().getStartTimestamp()).isEqualTo(expectedDate.atTime(10, 0));
        assertThat(preview.getMeeting().getEndTimestamp()).isEqualTo(expectedDate.atTime(11, 0));
        assertThat(preview.getExtractedEmail()).isEqualTo("antonsson@test.com");
        assertThat(preview.getMeeting().getParticipants().get(0).getEmail()).isEqualTo("antonsson@test.com");
    }

    @Test
    void previewCommandUsesSpokenYearAndClockTime() {
        String transcription = "jag har ett möte 3 mars 2027 kl 9:30";
        VoiceCommandPreviewDTO unknownPreview = new VoiceCommandPreviewDTO();
        unknownPreview.setType(VoiceCommandType.UNKNOWN);
        when(openAIService.analyzeVoiceCommand(transcription)).thenReturn(unknownPreview);

        VoiceCommandPreviewDTO preview = commandProcessorService.previewCommand(transcription);

        assertThat(preview.getMeeting().getStartTimestamp()).isEqualTo(LocalDateTime.of(2027, 3, 3, 9, 30));
    }

    @Test
    void previewCommandReadsSpokenSnabelA() {
        String transcription = "möte i morgon klockan 10 med anna snabel-a test.se";
        VoiceCommandPreviewDTO unknownPreview = new VoiceCommandPreviewDTO();
        unknownPreview.setType(VoiceCommandType.UNKNOWN);
        when(openAIService.analyzeVoiceCommand(transcription)).thenReturn(unknownPreview);

        VoiceCommandPreviewDTO preview = commandProcessorService.previewCommand(transcription);

        assertThat(preview.getExtractedEmail()).isEqualTo("anna@test.se");
    }


    @Test
    void previewCommandPrefersSpokenDateAndTimeOverModelGuess() {
        String transcription = "boka ett möte med anna i morgon klockan 10";
        LocalDate tomorrow = LocalDate.now(AppTimeZone.DEFAULT).plusDays(1);
        MeetingRequestDTO modelMeeting = new MeetingRequestDTO();
        modelMeeting.setTitle(" ");
        modelMeeting.setStartTimestamp(tomorrow.minusDays(1).atTime(10, 0));
        modelMeeting.setEndTimestamp(tomorrow.minusDays(1).atTime(12, 0));
        VoiceCommandPreviewDTO modelPreview = new VoiceCommandPreviewDTO();
        modelPreview.setType(VoiceCommandType.MEETING);
        modelPreview.setMeeting(modelMeeting);
        when(openAIService.analyzeVoiceCommand(transcription)).thenReturn(modelPreview);

        VoiceCommandPreviewDTO preview = commandProcessorService.previewCommand(transcription);

        assertThat(preview.getMeeting().getStartTimestamp()).isEqualTo(tomorrow.atTime(10, 0));
        assertThat(preview.getMeeting().getEndTimestamp()).isEqualTo(tomorrow.atTime(11, 0));
        assertThat(preview.getMeeting().getTitle()).isEqualTo("Möte");
    }

    @Test
    void approveWorkMeetingSendsOnlyTheTimeToGoogle() throws IOException {
        when(meetingRepository.save(any(Meeting.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(googleCalendarService.createWorkBlock(any(), any(), anyBoolean())).thenReturn("block-1");

        VoiceCommandApprovalResponseDTO body = approve(workMeeting());

        verify(googleCalendarService).createWorkBlock(
                LocalDateTime.of(2027, 1, 11, 10, 0), LocalDateTime.of(2027, 1, 11, 11, 0), false);
        ArgumentCaptor<Meeting> saved = ArgumentCaptor.forClass(Meeting.class);
        verify(meetingRepository, times(2)).save(saved.capture());
        assertThat(saved.getValue().getGoogleEventId()).isEqualTo("block-1");
        verify(googleCalendarService, never()).createEvent(any());
        assertThat(body.isGoogleSynced()).isTrue();
        assertThat(((MeetingResponseDTO) body.getSaved()).getArea()).isEqualTo(ItemArea.WORK);
        assertThat(((MeetingResponseDTO) body.getSaved()).getTitle()).isEqualTo("Lönesamtal med Anna");
    }

    @Test
    void approveWorkMeetingExplainsThatTheWorkCalendarIsMissing() throws IOException {
        when(meetingRepository.save(any(Meeting.class))).thenAnswer(invocation -> invocation.getArgument(0));
        doThrow(new WorkCalendarNotFoundException("Jobb - blockerad tid"))
                .when(googleCalendarService).createWorkBlock(any(), any(), anyBoolean());

        VoiceCommandApprovalResponseDTO body = approve(workMeeting());

        assertThat(body.isGoogleSynced()).isFalse();
        assertThat(body.getMessage()).contains("Jobb - blockerad tid");
        verify(googleCalendarService, never()).createEvent(any());
    }

    @Test
    void approveWorkTodoDoesNotMentionGoogle() {
        when(todoRepository.save(any(TodoItem.class))).thenAnswer(invocation -> invocation.getArgument(0));
        TodoItemRequestDTO todo = new TodoItemRequestDTO();
        todo.setDescription("Skriv klart offerten");
        todo.setArea(ItemArea.WORK);
        VoiceCommandApprovalRequestDTO request = new VoiceCommandApprovalRequestDTO();
        request.setType(VoiceCommandType.TODO);
        request.setTodo(todo);

        VoiceCommandApprovalResponseDTO body = approve(request);

        assertThat(((TodoItemResponseDTO) body.getSaved()).getArea()).isEqualTo(ItemArea.WORK);
        assertThat(body.getGoogleService()).isNull();
    }

    private VoiceCommandApprovalResponseDTO approve(VoiceCommandApprovalRequestDTO request) {
        return (VoiceCommandApprovalResponseDTO) commandProcessorService.approveCommand(request).getBody();
    }

    private static VoiceCommandApprovalRequestDTO workMeeting() {
        Participants participant = new Participants();
        participant.setEmail("anna@example.com");
        MeetingRequestDTO meeting = new MeetingRequestDTO();
        meeting.setTitle("Lönesamtal med Anna");
        meeting.setStartTimestamp(LocalDateTime.of(2027, 1, 11, 10, 0));
        meeting.setEndTimestamp(LocalDateTime.of(2027, 1, 11, 11, 0));
        meeting.setParticipants(List.of(participant));
        meeting.setArea(ItemArea.WORK);
        VoiceCommandApprovalRequestDTO request = new VoiceCommandApprovalRequestDTO();
        request.setType(VoiceCommandType.MEETING);
        request.setMeeting(meeting);
        return request;
    }
}
