package com.wfm.integrated.integration.testresult.web;

import com.wfm.integrated.integration.testresult.ExternalTestResultService;
import com.wfm.integrated.integration.testresult.dto.TestResultDtos.TestResultResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Task Details pane: JWT-authenticated listing of external test results for one task instance.
 * Distinct from {@code /integration/test-results}, which is the inbound API-key surface.
 */
@RestController
@Tag(name = "Task Test Results", description = "External test results linked to a task instance")
public class TaskExternalTestResultController {

    private final ExternalTestResultService testResultService;

    public TaskExternalTestResultController(ExternalTestResultService testResultService) {
        this.testResultService = testResultService;
    }

    @Operation(
            summary = "List external test results for a task",
            description = "Returns results linked to the task instance, newest measurement first. "
                    + "History is omitted. An empty array means the task has no linked results.",
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Results (possibly empty)",
                        content = @Content(
                                mediaType = MediaType.APPLICATION_JSON_VALUE,
                                array = @ArraySchema(schema = @Schema(implementation = TestResultResponse.class)))),
                @ApiResponse(responseCode = "401", description = "Missing or invalid JWT"),
                @ApiResponse(responseCode = "404", description = "Task instance not found")
            })
    @GetMapping(value = "/task-instances/{taskId}/test-results", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<TestResultResponse> listByTask(@PathVariable String taskId) {
        return testResultService.listByTaskId(taskId);
    }

    @Operation(
            summary = "Get the latest external test result for a task",
            description = "Returns the newest result linked to the task instance. Newest is the latest "
                    + "measuredAt, then the latest receivedAt. History is omitted.",
            responses = {
                @ApiResponse(
                        responseCode = "200",
                        description = "Latest result",
                        content = @Content(
                                mediaType = MediaType.APPLICATION_JSON_VALUE,
                                schema = @Schema(implementation = TestResultResponse.class))),
                @ApiResponse(responseCode = "401", description = "Missing or invalid JWT"),
                @ApiResponse(
                        responseCode = "404",
                        description = "Task instance not found, or the task has no linked results")
            })
    @GetMapping(value = "/task-instances/{taskId}/test-results/latest", produces = MediaType.APPLICATION_JSON_VALUE)
    public TestResultResponse latestByTask(@PathVariable String taskId) {
        return testResultService.latestByTaskId(taskId);
    }
}
