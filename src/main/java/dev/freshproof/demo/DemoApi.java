package dev.freshproof.demo;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@RestController @Profile({"demo","test"}) @RequestMapping("/demo")
public class DemoApi {
    private final ScenarioService scenarios;
    private final IncidentCheck incident;
    public DemoApi(ScenarioService scenarios,IncidentCheck incident) { this.scenarios=scenarios;this.incident=incident; }
    @GetMapping(value="/scenarios",produces="text/plain;charset=UTF-8") public String list() { return String.join("\n",scenarios.list())+"\n"; }
    @PostMapping(value="/scenarios/{id}",produces="text/plain;charset=UTF-8") public String run(@PathVariable String id) { return scenarios.run(id); }
    @PostMapping(value="/incident-check",produces="text/plain;charset=UTF-8") public String incident() { return incident.check(); }
}
