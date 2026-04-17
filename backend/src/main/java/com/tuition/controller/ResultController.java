package com.tuition.controller;

import com.tuition.model.Result;
import com.tuition.repository.ResultRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/results")
public class ResultController {

    @Autowired private ResultRepository resultRepo;

    @GetMapping
    public List<Result> getAll() { return resultRepo.findAll(); }

    @GetMapping("/{id}")
    public ResponseEntity<Result> getById(@PathVariable Long id) {
        return resultRepo.findById(id).map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/student/{studentId}")
    public List<Result> getByStudent(@PathVariable Long studentId) {
        return resultRepo.findByStudentId(studentId);
    }

    @GetMapping("/batch/{batchId}")
    public List<Result> getByBatch(@PathVariable Long batchId) {
        return resultRepo.findByBatchId(batchId);
    }

    @GetMapping("/student/{studentId}/batch/{batchId}")
    public List<Result> getByStudentAndBatch(@PathVariable Long studentId,
                                              @PathVariable Long batchId) {
        return resultRepo.findByStudentIdAndBatchId(studentId, batchId);
    }

    @PostMapping
    public ResponseEntity<?> create(@RequestBody Result result) {
        String validationMessage = validateResult(result);
        if (validationMessage != null) {
            return ResponseEntity.badRequest().body(Map.of("message", validationMessage));
        }

        applyGrade(result);
        return ResponseEntity.ok(resultRepo.save(result));
    }

    @PostMapping("/bulk")
    public ResponseEntity<?> createBulk(@RequestBody List<Result> results) {
        for (int i = 0; i < results.size(); i++) {
            Result r = results.get(i);
            String validationMessage = validateResult(r);
            if (validationMessage != null) {
                return ResponseEntity.badRequest().body(Map.of("message", "Row " + (i + 1) + ": " + validationMessage));
            }
            applyGrade(r);
        }
        return ResponseEntity.ok(resultRepo.saveAll(results));
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> update(@PathVariable Long id, @RequestBody Result updated) {
        String validationMessage = validateResult(updated);
        if (validationMessage != null) {
            return ResponseEntity.badRequest().body(Map.of("message", validationMessage));
        }

        return resultRepo.findById(id).map(r -> {
            r.setExamName(updated.getExamName());
            r.setMarksObtained(updated.getMarksObtained());
            r.setTotalMarks(updated.getTotalMarks());
            r.setExamDate(updated.getExamDate());
            r.setRemarks(updated.getRemarks());
            applyGrade(r);
            return ResponseEntity.ok(resultRepo.save(r));
        }).orElse(ResponseEntity.notFound().build());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> delete(@PathVariable Long id) {
        resultRepo.deleteById(id);
        return ResponseEntity.ok(Map.of("message","Deleted"));
    }

    private String validateResult(Result result) {
        if (result == null) return "Invalid request body";

        if (result.getStudent() == null || result.getStudent().getId() == null) {
            return "Student is required";
        }
        if (result.getBatch() == null || result.getBatch().getId() == null) {
            return "Batch is required";
        }
        if (result.getExamName() == null || result.getExamName().trim().isEmpty()) {
            return "Exam name is required";
        }
        if (result.getMarksObtained() == null) {
            return "Marks obtained is required";
        }
        if (result.getTotalMarks() == null) {
            return "Total marks is required";
        }

        BigDecimal marks = result.getMarksObtained().stripTrailingZeros();
        BigDecimal total = result.getTotalMarks().stripTrailingZeros();

        if (marks.scale() > 0) {
            return "Marks obtained must be a whole number";
        }
        if (marks.compareTo(BigDecimal.ZERO) < 0 || marks.compareTo(BigDecimal.valueOf(100)) > 0) {
            return "Marks obtained must be between 0 and 100";
        }
        if (total.scale() > 0) {
            return "Total marks must be a whole number";
        }
        if (total.compareTo(BigDecimal.valueOf(100)) != 0) {
            return "Total marks must be 100";
        }

        if (result.getExamDate() != null && result.getExamDate().isAfter(LocalDate.now())) {
            return "Exam date cannot be in the future";
        }

        result.setExamName(result.getExamName().trim());
        result.setMarksObtained(marks);
        result.setTotalMarks(total);
        if (result.getRemarks() != null) {
            String remarks = result.getRemarks().trim();
            result.setRemarks(remarks.isEmpty() ? null : remarks);
        }

        return null;
    }

    private void applyGrade(Result result) {
        if (result.getMarksObtained() != null && result.getTotalMarks() != null) {
            double pct = result.getMarksObtained().doubleValue() /
                         result.getTotalMarks().doubleValue() * 100;
            result.setGrade(
                pct >= 75 ? "A" : pct >= 65 ? "B" : pct >= 55 ? "C" :
                pct >= 35 ? "S" : "F"
            );
        }
    }
}
