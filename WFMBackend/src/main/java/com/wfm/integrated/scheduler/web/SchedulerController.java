package com.wfm.integrated.scheduler.web;

import com.wfm.integrated.scheduler.domain.AnalystDocument;
import com.wfm.integrated.scheduler.domain.JobDocument;
import com.wfm.integrated.scheduler.service.SchedulerService;
import com.wfm.integrated.security.SecuritySupport;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SchedulerController {

    private final SchedulerService schedulerService;

    public SchedulerController(SchedulerService schedulerService) {
        this.schedulerService = schedulerService;
    }

    @GetMapping("/scheduler/health")
    public Map<String, String> health() {
        return Map.of("status", "healthy", "service", "scheduler-service");
    }

    @PostMapping("/jobs")
    @ResponseStatus(HttpStatus.CREATED)
    public JobDocument createJob(@RequestBody JobDocument body) {
        return schedulerService.createJob(body, SecuritySupport.tenantId(), SecuritySupport.userId());
    }

    @GetMapping("/jobs/{jobId}")
    public JobDocument getJob(@PathVariable String jobId) {
        return schedulerService.getJob(jobId, SecuritySupport.tenantId());
    }

    @GetMapping("/jobs")
    public List<JobDocument> listJobs(
            @RequestParam(defaultValue = "0") int skip, @RequestParam(defaultValue = "100") int limit) {
        return schedulerService.listJobs(SecuritySupport.tenantId(), skip, limit);
    }

    @PutMapping("/jobs/{jobId}")
    public JobDocument updateJob(@PathVariable String jobId, @RequestBody JobDocument body) {
        return schedulerService.updateJob(jobId, SecuritySupport.tenantId(), body, SecuritySupport.userId());
    }

    @DeleteMapping("/jobs/{jobId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteJob(@PathVariable String jobId) {
        schedulerService.deleteJob(jobId, SecuritySupport.tenantId());
    }

    @PostMapping("/jobs/{jobId}/schedule")
    public Map<String, Object> scheduleJob(@PathVariable String jobId) {
        return schedulerService.scheduleJob(jobId, SecuritySupport.tenantId());
    }

    @PostMapping("/analysts")
    @ResponseStatus(HttpStatus.CREATED)
    public AnalystDocument createAnalyst(@RequestBody AnalystDocument body) {
        return schedulerService.createAnalyst(body, SecuritySupport.tenantId(), SecuritySupport.userId());
    }

    @GetMapping("/analysts/{analystId}")
    public AnalystDocument getAnalyst(@PathVariable String analystId) {
        return schedulerService.getAnalyst(analystId, SecuritySupport.tenantId());
    }

    @GetMapping("/analysts")
    public List<AnalystDocument> listAnalysts(
            @RequestParam(defaultValue = "0") int skip, @RequestParam(defaultValue = "100") int limit) {
        return schedulerService.listAnalysts(SecuritySupport.tenantId(), skip, limit);
    }

    @PutMapping("/analysts/{analystId}")
    public AnalystDocument updateAnalyst(@PathVariable String analystId, @RequestBody AnalystDocument body) {
        return schedulerService.updateAnalyst(
                analystId, SecuritySupport.tenantId(), body, SecuritySupport.userId());
    }

    @DeleteMapping("/analysts/{analystId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteAnalyst(@PathVariable String analystId) {
        schedulerService.deleteAnalyst(analystId, SecuritySupport.tenantId());
    }

    @GetMapping("/reports/orders/{orderId}/jobs-summary")
    public Map<String, Object> orderJobsSummary(@PathVariable String orderId) {
        return schedulerService.orderJobsSummary(orderId, SecuritySupport.tenantId());
    }
}
