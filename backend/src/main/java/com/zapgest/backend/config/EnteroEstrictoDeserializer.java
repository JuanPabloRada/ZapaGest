package com.zapgest.backend.config;

import tools.jackson.core.JsonParser;
import tools.jackson.core.JsonToken;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ValueDeserializer;

// Observacion del profesor (Sprint 2): una cantidad no puede cambiar en silencio.
// Por defecto Jackson convierte 10.5 en 10 sin avisar. Este lector solo acepta numeros enteros
// del JSON; un decimal o un texto responde 400 ("La solicitud contiene datos invalidos.").
// Se usa con @JsonDeserialize(using = EnteroEstrictoDeserializer.class) en los campos de cantidad.
public class EnteroEstrictoDeserializer extends ValueDeserializer<Integer> {

    @Override
    public Integer deserialize(JsonParser p, DeserializationContext ctxt) {
        if (p.currentToken() == JsonToken.VALUE_NUMBER_INT) {
            return p.getIntValue();
        }
        return (Integer) ctxt.handleUnexpectedToken(Integer.class, p);
    }
}
