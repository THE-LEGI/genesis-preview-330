package org.genesis.preview;

import java.util.HashMap;
import java.util.Map;

/**
 * Update 30: German texts for the app's fixed interface labels (menus, buttons, titles, hints).
 * Only exact interface strings are looked up; chat content, notes and results are never translated.
 * Texts that are missing here stay English.
 */
final class UiGerman {
    private UiGerman() {}
    static final Map<String, String> TEXT = new HashMap<>();
    private static void put(String en, String de) { TEXT.put(en, de); }
    static {
        // Main screen and access
        put("How can I help?", "Wie kann ich helfen?");
        put("Ask GENESIS", "Frag GENESIS");
        put("Unlock your GENESIS", "Entsperre deine GENESIS");
        put("Unlock", "Entsperren");
        put("Owner passphrase", "Eigentümer-Passphrase");
        put("Current owner passphrase", "Aktuelle Eigentümer-Passphrase");
        put("New owner passphrase", "Neue Eigentümer-Passphrase");
        put("Repeat passphrase", "Passphrase wiederholen");
        put("Create new installation", "Neu anfangen");
        put("Retry startup", "Start erneut versuchen");
        put("Web off", "Web aus");
        put("Web allowed", "Web erlaubt");
        put("Answer details", "Antwortdetails");
        put("Read aloud", "Vorlesen");
        put("Continue answer", "Antwort fortsetzen");
        put("New chat", "Neuer Chat");
        put("Original model response · review required", "Ursprüngliche Modellantwort · Prüfung nötig");
        // Common buttons
        put("Cancel", "Abbrechen");
        put("Close", "Schließen");
        put("OK", "OK");
        put("Confirm", "Bestätigen");
        put("Save", "Speichern");
        put("Search", "Suchen");
        put("Remove", "Entfernen");
        put("Install", "Installieren");
        put("Enable", "Einschalten");
        put("Turn on", "Einschalten");
        put("Turn off", "Ausschalten");
        put("Not yet", "Noch nicht");
        put("Open settings", "Einstellungen öffnen");
        put("Open in browser", "Im Browser öffnen");
        put("Review", "Prüfen");
        put("Run", "Ausführen");
        put("Start", "Starten");
        put("Test", "Testen");
        put("Use", "Verwenden");
        put("Discard", "Verwerfen");
        put("Download", "Herunterladen");
        put("Choose file", "Datei wählen");
        put("Authorize", "Erlauben");
        put("Revoke", "Widerrufen");
        put("Connect", "Verbinden");
        put("Configure", "Einrichten");
        put("Send", "Senden");
        put("Record", "Aufnehmen");
        put("Analyze", "Analysieren");
        put("Mark resolved", "Als erledigt markieren");
        // Main menu
        put("GENESIS", "GENESIS");
        put("Research & learning", "Recherche & Lernen");
        put("Password protection", "Passwortschutz");
        put("Package tools", "Paket-Werkzeuge");
        put("Advanced workspace", "Erweiterter Arbeitsbereich");
        put("Intelligence & capabilities", "Intelligenz & Fähigkeiten");
        put("System diagnostics", "Systemdiagnose");
        put("Development charter", "Entwicklungs-Charta");
        put("Release readiness", "Release-Bereitschaft");
        // Settings
        put("Appearance", "Darstellung");
        // Memory
        put("Search memory", "Erinnerungen durchsuchen");
        put("Search past chats", "Frühere Chats durchsuchen");
        put("Save note", "Notiz speichern");
        put("Review knowledge & connections", "Wissen & Verbindungen prüfen");
        put("Recall unified memory", "Gedächtnis abrufen");
        // Research
        put("Research", "Recherche");
        put("Deep research (3 source families)", "Tiefe Recherche (3 Quellenarten)");
        put("Learn from a public topic", "Aus einem öffentlichen Thema lernen");
        put("Learn from extended public evidence", "Aus erweiterten öffentlichen Belegen lernen");
        put("Research results", "Rechercheergebnisse");
        put("Research notifications", "Recherche-Benachrichtigungen");
        put("Turn internet off", "Internet ausschalten");
        put("Enable internet research?", "Internet-Recherche einschalten?");
        put("Confirm public research", "Öffentliche Recherche bestätigen");
        put("Smart routing & online context", "Intelligente Weiterleitung & Online-Kontext");
        // Model
        put("Release loaded model", "Geladenes Modell freigeben");
        put("Local generation speed settings", "Geschwindigkeit der lokalen Antworten");
        put("Generation preferences", "Antwort-Einstellungen");
        // Voice
        put("Voice settings", "Spracheinstellungen");
        put("Dictation", "Diktat");
        put("Speech language", "Sprache für Sprechen & Hören");
        put("Stop speech", "Sprechen stoppen");
        put("Stop voice", "Stimme stoppen");
        put("Start voice conversation", "Sprachgespräch starten");
        put("Start hands-free conversation", "Freihändiges Gespräch starten");
        put("Interrupt & listen", "Unterbrechen & zuhören");
        put("Voice diagnostics", "Sprachdiagnose");
        put("Android speech settings", "Android-Spracheinstellungen");
        put("On-device microphone", "Mikrofon auf dem Gerät");
        put("Send recording", "Aufnahme senden");
        put("Finish recording", "Aufnahme beenden");
        // Storage and updates
        put("Export encrypted backup", "Verschlüsselte Sicherung exportieren");
        put("Native Update Center", "Update-Center");
        put("Install downloaded update", "Heruntergeladenes Update installieren");
        put("Check builds on GitHub", "Builds auf GitHub ansehen");
        put("Check for updates", "Nach Updates suchen");
        put("Check & download update", "Update prüfen & herunterladen");
        put("Install verified download", "Geprüften Download installieren");
        put("Allow updates", "Updates erlauben");
        put("Release notes", "Versionshinweise");
        put("Automatic updates", "Automatische Updates");
        put("Update notifications", "Update-Benachrichtigungen");
        put("Notifications", "Benachrichtigungen");
        put("What do you need?", "Was brauchst du?");
        put("Find a package", "Paket finden");
    }
}
