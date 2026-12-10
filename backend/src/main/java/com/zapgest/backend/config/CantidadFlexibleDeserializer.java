package com.zapgest.backend.config;

import java.util.regex.Pattern;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

// Cantidades de ingreso y traslado. Siguen siendo enteros estrictos (10.5 o "10,5" => 400, nunca se
// redondea en silencio), pero se aceptan los formatos con separador de miles que escribe la gente:
// 10000, "10000", "10.000" y "10,000" valen todos 10000.
// Regla: o son solo digitos, o son grupos de exactamente 3 digitos separados por el mismo separador
// (punto o coma). Por eso "10.5" y "1.50" se rechazan: no son un entero con miles.
public class CantidadFlexibleDeserializer extends ValueDeserializer<Integer> {

    private static final Pattern SOLO_DIGITOS = Pattern.compile("\\d{1,10}");
    private static final Pattern MILES_PUNTO = Pattern.compile("[1-9]\\d{0,2}(\\.\\d{3})+");
    private static final Pattern MILES_COMA = Pattern.compile("[1-9]\\d{0,2}(,\\d{3})+");

    @Override
    public Integer deserialize(JsonParser p, DeserializationContext ctxt) {
        JsonToken token = p.currentToken();
        if (token == JsonToken.VALUE_NUMBER_INT) {
            return p.getIntValue();
        }
        if (token == JsonToken.VALUE_STRING) {
            Integer valor = interpretar(p.getString());
            if (valor != null) {
                return valor;
            }
        }
        return (Integer) ctxt.handleUnexpectedToken(Integer.class, p);
    }

    // Devuelve la cantidad entera o null si el texto no es un entero valido.
    static Integer interpretar(String texto) {
        if (texto == null) {
            return null;
        }
        String limpio = texto.trim();
        if (MILES_PUNTO.matcher(limpio).matches() || MILES_COMA.matcher(limpio).matches()) {
            limpio = limpio.replace(".", "").replace(",", "");
        } else if (!SOLO_DIGITOS.matcher(limpio).matches()) {
            return null;
        }
        long valor = Long.parseLong(limpio);
        return valor > Integer.MAX_VALUE ? null : (int) valor;
    }
}
