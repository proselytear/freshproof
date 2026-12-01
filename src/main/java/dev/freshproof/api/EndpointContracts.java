package dev.freshproof.api;

import org.springframework.stereotype.Component;
import org.yaml.snakeyaml.Yaml;
import java.nio.file.*;
import java.util.*;

@Component
public class EndpointContracts {
    public static final List<String> FIELDS=List.of("action","claim","data","evidence","without_evidence","budget","owner");
    public Map<String,Map<String,Object>> load() {
        Map<String,Map<String,Object>> result=new TreeMap<>();
        try(var paths=Files.list(Path.of("docs/contracts"))) {
            for(Path path:paths.filter(p -> p.toString().endsWith(".yaml")).toList()) {
                Map<String,Object> contract=new Yaml().load(Files.readString(path));
                for(String f:FIELDS) if(!contract.containsKey(f) || contract.get(f).toString().isBlank()) throw new IllegalStateException("Missing "+f+" in "+path);
                result.put(path.getFileName().toString(),contract);
            }
        } catch(java.io.IOException e) { throw new IllegalStateException(e); }
        if(result.size()!=3) throw new IllegalStateException("Three endpoint contracts required");
        return result;
    }
}
