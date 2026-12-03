package cn.sec.hn.lqedu.console.alert;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/slos")
public class SloController {

    private final SloService slos;

    public SloController(SloService slos) {
        this.slos = slos;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return slos.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody SloService.SloRequest request,
                                      HttpServletRequest httpRequest) {
        return slos.create(request, httpRequest);
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable String id,
                                      @RequestBody SloService.SloRequest request,
                                      HttpServletRequest httpRequest) {
        return slos.update(id, request, httpRequest);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id, HttpServletRequest httpRequest) {
        slos.delete(id, httpRequest);
    }
}
