package app.hms.shared.fhir;

import app.hms.shared.coding.CodeableConcept;
import app.hms.shared.coding.Systems;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Tiny FHIR R4 JSON builder. Resources are emitted as plain maps so the relational model
 * never depends on a FHIR library; swap in HAPI later behind the same mappers if needed.
 */
public final class Fhir {
    private Fhir() {}

    public static Map<String, Object> resource(String type, Object id) {
        var m = new LinkedHashMap<String, Object>();
        m.put("resourceType", type);
        m.put("id", String.valueOf(id));
        return m;
    }

    /** FHIR CodeableConcept with a single coding. */
    public static Map<String, Object> concept(CodeableConcept c) {
        var coding = new LinkedHashMap<String, Object>();
        coding.put("system", c.system());
        if (c.version() != null) coding.put("version", c.version());
        coding.put("code", c.code());
        if (c.display() != null) coding.put("display", c.display());
        var cc = new LinkedHashMap<String, Object>();
        cc.put("coding", List.of(coding));
        if (c.display() != null) cc.put("text", c.display());
        return cc;
    }

    public static Map<String, Object> ref(String type, Object id) {
        return Map.of("reference", type + "/" + id);
    }

    public static Map<String, Object> quantity(Number value, String ucum) {
        var q = new LinkedHashMap<String, Object>();
        q.put("value", value);
        if (ucum != null) { q.put("unit", ucum); q.put("system", Systems.UCUM); q.put("code", ucum); }
        return q;
    }
}
