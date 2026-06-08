package org.example.controller;

import org.example.service.UserService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Collections;
import java.util.Map;

@RestController
@RequestMapping("/api/upload")
public class UploadController {

    private final UserService userService;

    public UploadController(UserService userService) {
        this.userService = userService;
    }

    @PostMapping
    public ResponseEntity<Map<String, String>> upload(@RequestParam("file") MultipartFile file) {
        String path = userService.saveFile(file);
        if (path != null) {
            return ResponseEntity.ok(Collections.singletonMap("url", path));
        }
        return ResponseEntity.status(500).body(Collections.singletonMap("error", "上传失败"));
    }
}
