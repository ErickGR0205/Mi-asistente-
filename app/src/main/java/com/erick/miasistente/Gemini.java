package com.erick.miasistente;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Llamada a la API de Gemini sin librerias externas. */
final class Gemini {
    private static final String BASE = "https://generativelanguage.googleapis.com/v1beta/models/";

    private static final String RESPALDO = "gemini-3.5-flash-lite";

    /** El servidor esta saturado o fallo: vale la pena reintentar. */
    private static final class Saturado extends IOException {
        Saturado(String mensaje) { super(mensaje); }
    }

    /** Intenta dos veces con el modelo elegido y despues con el de respaldo. */
    static String responder(String clave, String modelo, String instrucciones, JSONArray historial)
            throws IOException, JSONException {
        try {
            return pedir(clave, modelo, instrucciones, historial);
        } catch (Saturado primero) {
            try {
                Thread.sleep(2000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw primero;
            }
        }
        try {
            return pedir(clave, modelo, instrucciones, historial);
        } catch (Saturado segundo) {
            if (RESPALDO.equals(modelo)) throw segundo;
            return pedir(clave, RESPALDO, instrucciones, historial);
        }
    }

    private static String pedir(String clave, String modelo, String instrucciones, JSONArray historial)
            throws IOException, JSONException {
        JSONArray contenidos = new JSONArray();
        // Solo los ultimos mensajes, empezando siempre por uno del usuario.
        int inicio = Math.max(0, historial.length() - 20);
        while (inicio < historial.length()
                && !"user".equals(historial.getJSONObject(inicio).getString("rol"))) {
            inicio++;
        }
        for (int i = inicio; i < historial.length(); i++) {
            JSONObject m = historial.getJSONObject(i);
            contenidos.put(new JSONObject()
                    .put("role", m.getString("rol"))
                    .put("parts", partes(m.getString("texto"))));
        }
        JSONObject cuerpo = new JSONObject()
                .put("system_instruction", new JSONObject().put("parts", partes(instrucciones)))
                .put("contents", contenidos);

        HttpURLConnection con = (HttpURLConnection) new URL(BASE + modelo + ":generateContent").openConnection();
        try {
            con.setRequestMethod("POST");
            con.setConnectTimeout(20000);
            con.setReadTimeout(90000);
            con.setRequestProperty("Content-Type", "application/json");
            con.setRequestProperty("x-goog-api-key", clave);
            con.setDoOutput(true);
            try (OutputStream out = con.getOutputStream()) {
                out.write(cuerpo.toString().getBytes(StandardCharsets.UTF_8));
            }
            int codigo = con.getResponseCode();
            String texto = leer(codigo < 400 ? con.getInputStream() : con.getErrorStream());
            if (codigo >= 400) {
                String mensaje = "Error " + codigo + ": " + mensajeDeError(texto);
                if (codigo == 500 || codigo == 503) throw new Saturado(mensaje);
                throw new IOException(mensaje);
            }
            JSONArray candidatos = new JSONObject(texto).optJSONArray("candidates");
            if (candidatos == null || candidatos.length() == 0) {
                throw new IOException("El modelo no devolvio respuesta.");
            }
            JSONObject contenido = candidatos.getJSONObject(0).optJSONObject("content");
            JSONArray trozos = contenido == null ? null : contenido.optJSONArray("parts");
            StringBuilder r = new StringBuilder();
            for (int i = 0; trozos != null && i < trozos.length(); i++) {
                JSONObject t = trozos.getJSONObject(i);
                if (!t.optBoolean("thought")) r.append(t.optString("text"));
            }
            if (r.length() == 0) throw new IOException("El modelo devolvio una respuesta vacia.");
            return r.toString().trim();
        } finally {
            con.disconnect();
        }
    }

    private static JSONArray partes(String texto) throws JSONException {
        return new JSONArray().put(new JSONObject().put("text", texto));
    }

    private static String leer(InputStream in) {
        if (in == null) return "";
        try (Scanner s = new Scanner(in, "UTF-8")) {
            return s.useDelimiter("\\A").hasNext() ? s.next() : "";
        }
    }

    private static String mensajeDeError(String json) {
        try {
            return new JSONObject(json).getJSONObject("error").getString("message");
        } catch (JSONException e) {
            return json;
        }
    }
}
