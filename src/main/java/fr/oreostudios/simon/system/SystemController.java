package fr.oreostudios.simon.system;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class SystemController {
    @GetMapping("/api/v1/status")
    Status status() {
        return new Status("Simon", "support-agent");
    }

    record Status(String name, String phase) {}
}
