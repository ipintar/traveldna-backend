package com.traveldna.backend.controller;

import com.traveldna.backend.model.PlaceLocation;
import com.traveldna.backend.service.GeoapifyService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RequiredArgsConstructor
@RestController
@RequestMapping("/api/places")
public class PlaceController {
    private final GeoapifyService service;

    @GetMapping("/search")
    List<PlaceLocation> search(@RequestParam String query) { return service.search(query); }
}
