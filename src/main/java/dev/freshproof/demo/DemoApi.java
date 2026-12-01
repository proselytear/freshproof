package dev.freshproof.demo;

import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.*;

@RestController @Profile({"demo","test"}) @RequestMapping("/demo")
public class DemoApi {
    private final ScenarioService scenarios;
    public DemoApi(ScenarioService scenarios) { this.scenarios=scenarios; }
    @GetMapping(value="/scenarios",produces="text/plain;charset=UTF-8") public String list() { return String.join("\n",scenarios.list())+"\n"; }
    @PostMapping(value="/scenarios/{id}",produces="text/plain;charset=UTF-8") public String run(@PathVariable String id) { return scenarios.run(id); }
}
