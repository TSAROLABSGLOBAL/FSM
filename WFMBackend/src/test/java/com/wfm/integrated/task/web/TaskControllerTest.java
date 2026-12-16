package com.wfm.integrated.task.web;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.wfm.integrated.order.repository.OrderSpringRepository;
import com.wfm.integrated.process.repository.TaskInstanceRepository;
import com.wfm.integrated.security.TokenPrincipal;
import com.wfm.integrated.task.domain.TaskNoteDocument;
import com.wfm.integrated.task.repository.TaskDocumentRepository;
import com.wfm.integrated.task.repository.TaskNoteRepository;
import com.wfm.integrated.testsupport.WebMvcTestSupport;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(TaskController.class)
@AutoConfigureMockMvc(addFilters = false)
@org.springframework.context.annotation.Import(WebMvcTestSupport.class)
class TaskControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private TaskNoteRepository noteRepository;

    @MockBean
    private TaskDocumentRepository documentRepository;

    @MockBean
    private TaskInstanceRepository taskInstanceRepository;

    @MockBean
    private OrderSpringRepository orderSpringRepository;

    @Test
    void notes_roundTrip() throws Exception {
        TaskNoteDocument saved = new TaskNoteDocument();
        saved.setId("note-1");
        saved.setTaskId("task-1");
        saved.setText("Checked site");
        saved.setCreatedBy("u1");
        saved.setCreatedAt(Instant.parse("2026-01-01T00:00:00Z"));
        saved.setUpdatedAt(saved.getCreatedAt());
        when(noteRepository.save(any(TaskNoteDocument.class))).thenReturn(saved);
        when(noteRepository.findByTaskIdOrderByCreatedAtAsc("task-1")).thenReturn(List.of(saved));

        var auth =
                new UsernamePasswordAuthenticationToken(
                        new TokenPrincipal("u1", "u1", "u@x", "default", List.of("admin")),
                        null,
                        List.of(new SimpleGrantedAuthority("admin")));

        mockMvc
                .perform(
                        post("/api/v1/tasks/task-1/notes")
                                .param("note", "Checked site")
                                .with(authentication(auth)))
                .andExpect(status().isOk());

        mockMvc
                .perform(get("/api/v1/tasks/task-1/notes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));
    }
}
