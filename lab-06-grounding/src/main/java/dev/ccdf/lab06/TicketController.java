package dev.ccdf.lab06;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class TicketController {

    record ClassifyRequest(String complaint) {
    }

    private final TicketService ticketService;

    public TicketController(TicketService ticketService) {
        this.ticketService = ticketService;
    }

    @PostMapping("/tickets/classify")
    public TicketService.Result classify(@RequestBody ClassifyRequest request) {
        if (request.complaint() == null || request.complaint().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "complaint is required");
        }
        return ticketService.classify(request.complaint());
    }
}
