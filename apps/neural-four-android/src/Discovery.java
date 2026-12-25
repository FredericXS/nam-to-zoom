package io.github.fredericxs.neuralfour;

import java.util.Locale;

/** USB host and the Android MIDI service can expose different device sets. */
final class Discovery {
    static final int ZOOM = 0x1686;
    static boolean candidate(int vendor, String description) {
        if (vendor == ZOOM) return true;
        String name = description.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
        return name.contains("ZOOMGSERIES") || name.contains("G1XFOUR")
            || name.contains("G1FOUR") || name.contains("ZOOMCORPORATION");
    }

    static String failure(int usbCount, int usbZoom, int midiCount) {
        if (usbZoom>0) return "Zoom visível no USB, sem porta MIDI disponível. Feche outros apps MIDI e reconecte o cabo com a tela desbloqueada.";
        if (usbCount==0 && midiCount==0)
            return "O Android não expôs nenhum dispositivo USB ou MIDI USB. Confira o cabo de dados e a alimentação da Zoom.";
        return "Há dispositivos conectados, mas nenhum identificado como Zoom. Copie o relatório.";
    }
}
