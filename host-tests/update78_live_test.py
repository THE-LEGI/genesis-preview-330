"""Update 78: live data. Which questions go to a service, which addresses are asked, and what is said from the answers. The network here is
made up (live78_samples.py: the exact form of every service, with invented numbers); the real services are asked by livecheck.py.
Run one part: python3.11 host-tests/update78_live_test.py weather"""
import datetime as dt, json, os, pathlib, random, re, sys, tempfile, time, urllib.parse

os.environ['TZ'] = 'Europe/Berlin'
time.tzset()
ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.dont_write_bytecode = True
sys.path[:0] = [str(ROOT / 'app/src/main/python'), str(ROOT / 'host-tests')]
import live78_samples as samples
import native_live as live
import native_livefacts as facts
import native_livetime as when
import native_liveweather as weather

passed = 0
NOW = dt.datetime(2026, 10, 14, 10, 37)                          # a Wednesday


def ok(value, label):
    global passed
    assert value, label
    passed += 1


def section(name):
    print('---', name)


class Core:
    """The few functions of the core that the module needs; the place is sealed there."""

    def __init__(self):
        self.saved = {}

    def setting(self, name, default=''):
        return self.saved.get(name, default)

    def put_setting(self, name, value):
        self.saved[name] = value

    def seal_text(self, text):
        return 'sealed:' + text[::-1]

    def online_enabled(self):
        return True

    def unpack_text(self, text):
        return text[7:][::-1] if text.startswith('sealed:') else text


def ask(text, german=True, net=None, core=None, online=True, keep=False):
    """One question with all its rounds, as LiveData.java does it. Returns the last answer of the module."""
    net, core = net or samples.Net(NOW), core or Core()
    if not keep:
        live._last['job'] = None
    out, got, rounds = live.run(core, 'live_ask', {'text': text, 'online': online}, german, net.now), {}, 0
    while 'requests' in out:
        rounds += 1
        ok(rounds <= 3 and out['requests'], 'at most three rounds: ' + text)
        job = json.loads(json.dumps(out['job']))                      # it goes through the app as text
        for r in out['requests']:
            ok(urllib.parse.urlsplit(r['url']).hostname in live.HOSTS and set(r) == {'name', 'url', 'keep'} and 0 < r['keep'] <= 86400, 'a known host: ' + r['url'])
            got[r['name']] = net.fetch(r['url'])
        out = live.run(core, 'live_next', {'job': job, 'got': got}, german, net.now)
    return out


def says(text, *parts, german=True, **more):
    out = ask(text, german, **more)
    said = out.get('answer', str(out))
    for part in parts:
        ok(part in said, text + ' → "' + part + '" is missing in: ' + said)
    return out


KOELN = {'live_place78': 'sealed:' + json.dumps({'name': 'Köln', 'region': 'Nordrhein-Westfalen', 'country': 'Deutschland', 'code': 'DE', 'lat': 50.93, 'lon': 6.95, 'land': False})[::-1]}


def at_home(place=KOELN):
    core = Core()
    core.saved.update(place)
    return core


NO = '''-|de|Hallo, wie geht es dir?
-|en|My son plays football
-|de|Mein Sohn spielt Fußball
-|de|Ich spiele gern Fußball
-|en|I play football on Sundays
-|de|Immer regnet es am Wochenende
-|de|Im Gebirge wechselt das Wetter schnell.
-|en|look up the weather in my notes
-|de|Such das Wetter in meinen Notizen
-|en|Never state current weather
-|de|Wie ist die Luft auf dem Mars?
-|de|Wie ist die Luft in der Atmosphäre des Mars zusammengesetzt?
-|en|How is the air in the tyres measured?
-|de|Welche Zutaten hat ein Käsekuchen?
-|en|What ingredients does a good curry have?
-|de|Meine Nummer ist 0151234567890
-|de|Was ist in 3017620422004?
-|de|Guten Morgen!
-|de|Guten Morgen Gen, was machst du heute?
-|en|Good morning!
-|de|Was hast du heute gemacht?
-|de|Erzähl mir einen Witz über das Wetter
-|de|Schreib ein Gedicht über den Regen
-|en|Write a poem about snow
-|de|Warum ist der Himmel blau?
-|de|Warum regnet es?
-|de|Wie entsteht ein Gewitter?
-|en|Why does it rain?
-|en|How is snow formed?
-|de|Was ist der Unterschied zwischen Wetter und Klima?
-|de|Wie ist das Klima in Spanien?
-|de|Bau mir eine Wetter-App
-|en|Make a weather widget
-|de|Schreib eine App, die das Wetter zeigt
-|de|Magst du Regen?
-|de|Ich mag den Winter
-|de|Mir ist kalt
-|de|Mir ist heute kalt
-|en|I'm cold
-|de|Wie hoch ist der Eiffelturm?
-|de|Wie warm ist es auf dem Mars?
-|de|Wie warm wird die Sonne?
-|en|How hot is the sun?
-|de|Bei welcher Temperatur kocht Wasser?
-|en|At what temperature does water boil?
-|de|Bei welcher Temperatur schmilzt Eis?
-|de|Wie warm muss der Backofen sein?
-|de|Wie warm ist mein Handy?
-|en|How hot is my phone?
-|de|Wie ist das Wetter in Spanien im August?
-|en|What is the weather in Spain usually like in May?
-|de|Was bedeutet Windstärke 8?
-|de|Wer hat den Regenschirm erfunden?
-|en|Who invented the umbrella?
-|de|Wo steht mein Regenschirm?
-|de|Der Film Sturm der Liebe
-|de|Wie heißt der Film mit dem Schnee?
-|de|Schneewittchen Märchen erzählen
-|de|Wer spielt Game of Thrones?
-|de|Übersetze: Es regnet
-|en|Translate "it is raining" into German
-|de|Was kostet ein Flug nach Berlin?
-|de|Was kostet ein Brot?
-|de|Was kostet das Deutschlandticket?
-|en|How much is a train ticket to Munich?
-|de|Ich habe 100 Euro gefunden
-|de|Ich habe heute 20 Euro ausgegeben
-|de|Ein Eis kostet 2 Euro
-|de|Ich brauche einen Euro
-|en|I paid 50 dollars for this
-|de|Was ist ein Euro?
-|de|Was ist Bitcoin?
-|en|What is Bitcoin?
-|de|Wie funktioniert Bitcoin?
-|en|How does Bitcoin work?
-|de|Wie viel Euro verdient ein Lehrer?
-|de|Was macht 15 % von 80 Euro?
-|de|Wie viel sind 3 mal 20 Euro?
-|de|Teile 100 Euro durch 4 Personen
-|en|Split 90 euros between 3 people
-|en|What is 20 pounds in kilograms?
-|en|How many pounds are in a kilogram?
-|en|How many kilograms are 10 pounds?
-|de|Wie viel Kilo sind 5 Pfund?
-|de|2 Pfund Mehl in Gramm
-|de|Wann hat Mozart Geburtstag?
-|de|Wann ist mein Geburtstag?
-|de|Wie viele Tage hat ein Jahr?
-|de|Wie viele Tage hat der Februar?
-|en|How many days are in a year?
-|en|How long is a marathon?
-|de|Wie lange dauert ein Flug nach New York?
-|de|Wie lange kocht man Eier?
-|de|Was ist Ostern?
-|de|Warum feiern wir Weihnachten?
-|en|Why do we celebrate Easter?
-|de|Was schenke ich zu Weihnachten?
-|de|Frohe Weihnachten!
-|en|Merry Christmas!
-|de|Schöne Ferien!
-|de|Ich habe Ferien
-|de|Ich habe heute frei
-|de|Erinnere mich morgen um 9 Uhr an den Arzt
-|en|Remind me tomorrow at 9 to call mum
-|de|Stell einen Wecker auf 7 Uhr
-|en|Set an alarm for 7 am
-|de|Lass uns Schach spielen
-|en|Let's play chess
-|de|Spielen wir heute Schach?
-|de|Spiel ein Spiel mit mir
-|de|Wer hat gestern gewonnen?
-|de|Wer hat die WM 2014 gewonnen?
-|en|Who won the World Cup in 2014?
-|de|Wann wurde Bayern München gegründet?
-|en|When was Borussia Dortmund founded?
-|de|Wie viele Einwohner hat Köln?
-|de|Wie viele Einwohner hat Bremen?
-|de|Wo liegt Freiburg?
-|de|Was kann man in Hamburg machen?
-|de|Wer ist der Trainer von Bayern München?
-|de|Wie groß ist das Stadion in Dortmund?
-|de|Erkläre mir die Abseitsregel
-|en|Explain the offside rule in football
-|de|Wie viele Spieler hat eine Fußballmannschaft?
-|de|Schreib eine Nachricht an Tom
-|en|Write a message to Tom
-|de|Lies meine Nachrichten vor
-|en|Read my messages
-|de|Ich habe eine gute Nachricht
-|en|I have good news
-|de|Was ist eine Nachricht?
-|de|Wie viele Kalorien verbrennt man beim Laufen?
-|en|How many calories should I eat per day?
-|de|Was ist Zucker?
-|de|Ist Zucker ungesund?
-|en|Is sugar bad for you?
-|de|Was sind Proteine?
-|de|Rezept für Pfannkuchen
-|en|Recipe for pancakes with little sugar
-|de|Wie viel Fett verbrennt man beim Radfahren?
-|de|Wie viel Salz ist im Meer?
-|de|Was war das stärkste Erdbeben aller Zeiten?
-|en|What causes earthquakes?
-|de|Was tun bei einem Erdbeben?
-|en|What should I do in an earthquake?
-|de|Wann war das Erdbeben in Lissabon 1755?
-|en|When was the great earthquake of San Francisco?
-|de|Wer bist du?
-|en|What can you do?
-|de|Was denkst du über Politik?
-|de|Fasse diesen Text zusammen
-|de|Wie sage ich auf Englisch Regenschirm?
-|de|Lerne Python
-|de|Mach das Licht heller, es ist dunkel
-|de|Ist es schlimm, wenn es dunkel ist?
-|en|Play some music
-|de|Spiel Musik von den Toten Hosen
-|de|Der BVB ist mein Lieblingsverein
-|en|Bayern is my favourite club
-|de|Was hältst du von der Bundesliga?
-|en|What do you think about football?
-|de|Mein Geld reicht nicht
-|en|I love rainy days
-|de|Ich liebe Regen
-|de|Es regnet hier
-|de|Heute scheint die Sonne
-|de|Hier regnet es seit drei Tagen
-|de|Heute war schönes Wetter
-|en|It is raining here today
-|en|What a beautiful sunset
-|en|My wind turbine is broken
-|de|Wie funktioniert ein Windrad?
-|de|Wie viel wiegt eine Tonne?
-|en|How far is the moon?
-|de|Was weißt du über mich?
-|de|Wie wird man Meteorologe?
-|de|Zeig mir ein Bild vom Sonnenuntergang
-|en|Draw a sunset
-|de|Male einen Sonnenaufgang
-|de|Hast du heute etwas Neues gelernt?
-|de|Was gibt es Neues bei dir?
-|en|What's new with you?
-|de|Was gibt's Neues?
-|en|Google the euro dollar rate
-|de|Recherchiere die Bundesliga-Tabelle
-|en|Please search on the internet for the weather in Berlin
-|en|research earthquakes in Japan
-|de|Lerne im Internet über das Wetter
-|de|Such bitte mal im Netz nach dem Wetter in Köln
-|en|Look up the word weather
-|en|Check this text for mistakes
-|de|Schau dir das Bild an
-|en|Tell me a joke about the weather
-|de|Prüfe, ob die Milch noch gut ist
'''
YES = '''weather|de|Wie ist das Wetter?
football|en|Who plays football today?
football|de|Welche Fußballspiele gibt es heute in der Bundesliga?
weather|de|Regnet es am Wochenende immer noch?
weather|de|Wie ist die Luft in Berlin?
weather|de|Wie ist die Luft heute?
weather|en|How is the air in Beijing?
food|de|Was ist in 3017620422003?
food|en|What's in 3017620422003?
food|de|Welche Zutaten hat Haferdrink von Oatly?
food|de|Welche Zutaten sind in der Milka Schokolade?
food|en|What ingredients does Nutella have?
football|en|When are the next DFB-Pokal matches?
weather|de|Wie wird das Wetter heute?
weather|de|Wetter
weather|de|wetter morgen
weather|de|Wetter Köln
weather|de|Wetter in Hamburg morgen Abend
weather|de|wie wird's wetter am wochenende in Rostock
weather|de|Hey Gen, wie wird das Wetter morgen in Essen?
weather|de|Kannst du mir sagen, wie das Wetter morgen wird?
weather|de|Sag mir bitte das Wetter für Stuttgart
weather|de|Wie sieht das Wetter nächste Woche aus?
weather|de|Regnet es morgen?
weather|de|Wird es heute noch regnen?
weather|de|Wann hört es auf zu regnen?
weather|de|Wann regnet es heute?
weather|de|Bleibt es morgen trocken?
weather|de|Brauche ich heute einen Schirm?
weather|de|Soll ich morgen einen Regenschirm mitnehmen?
weather|de|Schneit es an Heiligabend?
weather|de|Gibt es dieses Wochenende Schnee in Garmisch-Partenkirchen?
weather|de|Wie kalt wird es heute Nacht?
weather|de|Wie warm wird es morgen in Rom?
weather|de|Wie viel Grad sind es draußen?
weather|de|Wie viel Grad hat es in Wien?
weather|de|Gibt es heute Gewitter?
weather|de|Wie stark ist der Wind heute?
weather|de|Ist es heute stürmisch auf Sylt?
weather|de|Wann geht die Sonne auf?
weather|de|Wann ist morgen Sonnenuntergang in Kiel?
weather|de|Wann wird es heute dunkel?
weather|de|Scheint morgen die Sonne?
weather|de|Wie hoch ist der UV-Index heute?
weather|de|Wie ist die Luft in Peking? Luftqualität
weather|de|Luftqualität Stuttgart
weather|de|Pollenflug morgen in Bonn
weather|de|Wie wird das Wetter am 20. Oktober in Dresden?
weather|de|Wetterbericht für St. Peter-Ording
weather|de|Gibt es morgen Frost?
weather|de|Ist es morgen neblig?
weather|de|Kann ich heute in kurzer Hose raus oder brauche ich eine Jacke?
weather|en|What's the weather?
weather|en|How's the weather today?
weather|en|weather tomorrow
weather|en|weather in Berlin
weather|en|What will the weather be like in San Francisco on Saturday?
weather|en|Is it going to rain today?
weather|en|Will it rain tomorrow in Manchester?
weather|en|Do I need an umbrella?
weather|en|Should I bring an umbrella tomorrow?
weather|en|Is it cold outside?
weather|en|How hot will it be tomorrow in Madrid?
weather|en|What's the temperature in Oslo?
weather|en|Will it snow this weekend in Innsbruck?
weather|en|How windy is it?
weather|en|When is sunset today?
weather|en|When does the sun rise tomorrow?
weather|en|What time does it get dark?
weather|en|What's the UV index?
weather|en|How is the air quality in Delhi?
weather|en|Tell me the forecast for next week
weather|en|Do I need a jacket tonight?
weather|en|any thunderstorms tomorrow?
money|de|Was sind 20 Dollar in Euro?
money|de|100 USD in EUR
money|de|Wie viel Euro sind 30 britische Pfund?
money|de|Wie ist der Eurokurs?
money|de|Wechselkurs Dollar
money|de|Wie viele Dollar bekomme ich für 50 Euro?
money|de|Rechne 200 Schweizer Franken in Euro um
money|de|Rechne mir 75 $ in € um
money|de|$20 in Euro
money|de|Wie viel ist ein Bitcoin wert?
money|de|Bitcoin Kurs
money|de|Wie steht der Bitcoin?
money|de|Was kostet Ethereum gerade?
money|de|Was sind 10.000 japanische Yen in Euro?
money|de|Wie viel sind 500 dänische Kronen?
money|de|Wie viel sind 500 schwedische Kronen in Euro?
money|en|How much is 20 dollars in euros?
money|en|Convert 100 euros to pounds
money|en|usd to eur
money|en|What's the exchange rate for the Swiss franc?
money|en|How many yen do I get for 100 euros?
money|en|price of bitcoin
money|en|How much is one bitcoin?
money|en|What is the euro worth in dollars?
holidays|de|Wann ist Ostern?
holidays|de|Wann ist nächstes Jahr Ostern?
holidays|de|Wann ist Heiligabend, welcher Wochentag?
holidays|de|Wie viele Tage bis Weihnachten?
holidays|de|Wie lange noch bis Weihnachten?
holidays|de|Wie oft noch schlafen bis Weihnachten?
holidays|de|Wann ist der nächste Feiertag?
holidays|de|Ist morgen Feiertag?
holidays|de|Ist Fronleichnam in Berlin ein Feiertag?
holidays|de|Welche Feiertage hat NRW 2027?
holidays|de|Feiertage in Bayern
holidays|de|Wann sind Sommerferien in NRW?
holidays|de|Wann sind Osterferien 2027 in Bayern?
holidays|de|Wann fangen die Ferien in Niedersachsen an?
holidays|de|Wann sind die nächsten Schulferien?
holidays|en|When is Easter next year?
holidays|en|How many days until New Year's Eve?
holidays|en|When is the next bank holiday?
holidays|en|Is Friday a public holiday in Bavaria?
holidays|en|When are the school holidays in Saxony?
holidays|en|How many days until 24 December?
football|de|Wann spielt Bayern München?
football|de|Wie hat der BVB gespielt?
football|de|Hat Schalke gewonnen?
football|de|Wie steht es bei Dortmund?
football|de|Wie ist das Spiel Bayern gegen Leipzig ausgegangen?
football|de|Gegen wen spielt Köln als nächstes?
football|de|Wann ist das nächste Spiel vom HSV?
football|de|Bundesliga Tabelle
football|de|Wer führt die Bundesliga an?
football|de|Wer ist Tabellenführer in der Bundesliga?
football|de|Auf welchem Platz steht Werder Bremen?
football|de|Welche Bundesliga-Spiele sind heute?
football|de|Wer spielt heute in der Bundesliga?
football|de|Bundesliga Spieltag
football|de|DFB-Pokal Ergebnisse
football|en|When does Bayern play?
football|en|Did Bayern win?
football|en|What was the score of the Dortmund match?
football|en|Bundesliga standings
football|en|Which Bundesliga games are on Saturday?
news|de|Was gibt es Neues in der Welt?
news|de|Nachrichten
news|de|Zeig mir die Nachrichten von heute
news|de|Was sind die Schlagzeilen?
news|de|Was ist heute in der Welt passiert?
news|de|Aktuelle Nachrichten zu Trump
news|de|Was sagt die Tagesschau?
news|de|Lies mir die neuesten Nachrichten vor
news|de|Computer-Nachrichten
news|en|What's the news?
news|en|Give me the latest news
news|en|news about Ukraine
news|en|What happened today?
news|en|top headlines
news|en|tech news
food|de|Wie viele Kalorien hat eine Coca-Cola?
food|de|Wie viel Zucker ist in Coca-Cola?
food|de|Kalorien Milka Schokolade
food|de|Was ist in Red Bull drin?
food|de|Inhaltsstoffe von Haribo Goldbären
food|de|Wie viel Eiweiß ist in Magerquark?
food|de|Nährwerte Haferflocken
food|de|Ist Ritter Sport Marzipan vegan?
food|en|How many calories does a Snickers have?
food|en|How much sugar is in Fanta?
food|en|ingredients of Pringles
food|en|nutrition facts of peanut butter
quakes|de|Gab es heute ein Erdbeben?
quakes|de|Wo war das letzte Erdbeben?
quakes|de|Aktuelle Erdbeben
quakes|de|Hat gerade die Erde gebebt? Gab es ein Beben?
quakes|en|Was there an earthquake today?
quakes|en|latest earthquakes
quakes|en|Any earthquakes in Japan this week?
weather|de|wetter köln
weather|de|köln wetter morgen
weather|de|Wetter Bad Homburg
weather|de|Wie wird das Wetter an Silvester in Berlin?
weather|de|Wie ist das Wetter in New York gerade?
weather|en|london weather
weather|en|what's the weather in new york today
weather|en|will it rain in the afternoon in Leeds
weather|de|wird es morgen in frankfurt am main regnen
weather|de|Regnet es in einer Stunde?
weather|de|Wie warm ist es bei uns?
weather|de|Wetter bei mir
weather|de|Wie ist das Wetter an meinem Ort?
weather|de|Hat es in Zürich geschneit?
weather|de|Wetter Montag Leipzig
weather|de|Wetter um 18 Uhr in Kassel
weather|en|weather at 6 pm in Dublin
weather|de|Brauch ich morgen früh in Ulm ne Jacke?
weather|de|Wetter 3 Tage
weather|de|7-Tage-Wetter Bremen
weather|de|Wie wird das Wetter nächsten Samstag am Bodensee?
weather|de|Wetter in der Schweiz
weather|de|Wetter auf Mallorca nächste Woche
weather|en|weather in the netherlands tomorrow
football|de|Wann spielt Bayern in Leipzig?
football|de|spielt der bvb heute
football|de|wie hat der hsv am wochenende gespielt
football|de|Hat Union Berlin verloren?
holidays|de|Wann sind Ferien in Sachsen-Anhalt?
holidays|de|Ist der 6. Januar in Bayern ein Feiertag?
holidays|de|Haben die Kinder in Berlin nächste Woche Ferien?
money|de|wieviel sind 50 pfund in euro
money|de|wie viel euro sind 12,99 dollar
money|de|Was sind 3,50 € in Dollar?
money|en|£35 in euros
money|de|100 Euro in Dollar umrechnen
food|de|kalorien von einem Snickers
food|de|Wie viel Zucker hat Fanta pro 100 ml?
food|en|Does Oreo contain milk? ingredients of Oreo
news|de|Was läuft heute in den Nachrichten?
news|de|Nachrichten auf Deutsch bitte
news|de|Was gibt es Neues in der Politik? Nachrichten
weather|de|Schau mal nach, wie das Wetter wird
weather|de|Schau im Internet, wie das Wetter wird
weather|en|Look up the weather in Berlin on the internet
weather|de|Schau nach, wie das Wetter morgen wird
weather|de|Kannst du mal nachsehen, ob es morgen regnet?
weather|de|Sieh nach, ob es heute noch regnet
weather|en|Can you check the weather for tomorrow?
weather|en|Check if it will rain tomorrow
weather|en|Check the weather
money|en|Check the euro dollar rate
football|de|Schau mal nach, wie Bayern gespielt hat
holidays|de|Finde heraus, wann die Sommerferien in NRW sind
quakes|en|Check whether there was an earthquake in Japan
food|en|Can you check how many calories are in Nutella?
'''

# ---- the parts -------------------------------------------------------------------------------------------------------

def days():
    section('Days, feasts and numbers')
    for date in ('2024-03-31', '2025-04-20', '2026-04-05', '2027-03-28', '2038-04-25', '2019-04-21', '1999-04-04'):
        ok(str(when.easter(int(date[:4]))) == date, 'Easter ' + date)
    for name, year, date in (('Himmelfahrt', 2026, '2026-05-14'), ('Fronleichnam', 2026, '2026-06-04'), ('Pfingsten', 2027, '2027-05-16'), ('Muttertag', 2026, '2026-05-10'), ('erster Advent', 2026, '2026-11-29'), ('erster Advent', 2023, '2023-12-03'), ('erster Advent', 2028, '2028-12-03'), ('Thanksgiving', 2026, '2026-11-26'),
                             ("New Year's Eve", 2026, '2026-12-31'), ("New Year", 2026, '2026-01-01'), ('Weihnachten', 2026, '2026-12-24'), ('Christmas Eve', 2026, '2026-12-24'), ('Christmas', 2026, '2026-12-25'), ('Rosenmontag', 2026, '2026-02-16')):
        ok(str(when.feast(name)[2](year)) == date, name + ' ' + date)
    for text, dates, part, hour, rest in (
            ('Wetter morgen Abend in Bonn', ['2026-10-15'], (17, 23), None, 'Wetter in Bonn'), ('am Morgen', [], (6, 11), None, ''), ('Guten Morgen, Wetter heute', ['2026-10-14'], None, None, ', Wetter'), ('übermorgen früh', ['2026-10-16'], (5, 10), None, ''), ('am Mittwoch', ['2026-10-21'], None, None, ''),
            ('nächsten Montag', ['2026-10-19'], None, None, ''), ('am Wochenende', ['2026-10-17', '2026-10-18'], None, None, ''), ('am 3.1.', ['2027-01-03'], None, None, ''), ('am 20. Oktober', ['2026-10-20'], None, None, ''), ('on 5 November', ['2026-11-05'], None, None, ''), ('on November 5th', ['2026-11-05'], None, None, ''), ('am 31.2.', [], None, None, 'am 31.2.'),
            ('um 15 Uhr', [], None, 15, ''), ('at 3 pm', [], None, 15, ''), ('at 12 am', [], None, 0, ''), ('in 3 Tagen', ['2026-10-17'], None, None, ''), ('in drei Tagen', ['2026-10-17'], None, None, ''), ('in zwei Stunden', ['2026-10-14'], None, 12, ''), ('tonight', ['2026-10-14'], (17, 23), None, ''), ('tomorrow morning', ['2026-10-15'], (6, 12), None, ''),
            ('gestern', ['2026-10-13'], None, None, ''), ('vorgestern', ['2026-10-12'], None, None, ''), ('2026-12-24', ['2026-12-24'], None, None, '')):
        w = when.when(text, NOW)
        ok([str(d) for d in w.days] == dates and w.part == part and w.hour == hour and (rest is None or w.rest == rest), '%s → %s %s %s "%s"' % (text, w.days, w.part, w.hour, w.rest))
    ok([str(d) for d in when.when('nächste Woche', NOW).days] == ['2026-10-%d' % d for d in range(19, 26)], 'next week is Monday to Sunday')
    ok([str(d) for d in when.when('diese Woche', NOW).days] == ['2026-10-%d' % d for d in range(14, 19)], 'this week ends on Sunday')
    ok([str(d) for d in when.when('am Wochenende', dt.datetime(2026, 10, 18, 9)).days] == ['2026-10-18'], 'on a Sunday the weekend is today')
    ok(when.number(1234.5, True, 2) == '1.234,50' and when.number(1234.5, False, 2) == '1,234.50' and when.number(-0.2, True) == '0' and when.number(-3, True) == '-3', 'numbers in both languages')
    ok(when.day_word(dt.date(2026, 10, 15), NOW.date(), True) == 'Morgen' and when.day_word(dt.date(2027, 1, 3), NOW.date(), False, False) == 'on Sunday, 3 January 2027', 'names of days')
    for text, value in (('1.234,50', 1234.5), ('1234', 1234), ('0,5', 0.5), ('12.50', 12.5), ('1.500', 1500), ('2 Mio', 2e6), ('10k', 10000), ('3 Milliarden', 3e9), ("1'200", 1200)):
        ok(facts._amount(text, True) == value, 'German amount ' + text)
    for text, value in (('1,234.50', 1234.5), ('1,500', 1500), ('1.500', 1.5), ('12,5', 12.5), ('2 million', 2e6)):
        ok(facts._amount(text, False) == value, 'English amount ' + text)


def questions():
    section('Which messages are questions for a live service')
    for line in NO.strip().splitlines() + YES.strip().splitlines():
        kind, lang, text = line.split('|', 2)
        live._last['job'] = None
        job = live.wanted(text, NOW, lang == 'de')
        ok((job['kind'] if job else '-') == kind, '%s → %s instead of %s' % (text, job, kind))
    for text, place in (('Wetter Köln', 'Köln'), ('wie wird das wetter in frankfurt am main', 'frankfurt am main'), ('Wetter in Bad Homburg vor der Höhe am Sonntag', 'Bad Homburg vor der Höhe'), ('weather in Paris, Texas', 'Paris, Texas'), ('Wetterbericht für St. Peter-Ording', 'St. Peter-Ording'), ('Kannst du mir sagen, wie das Wetter wird?', ''), ('7-Tage-Wetter Bremen', 'Bremen'),
                        ('What time does it get dark?', ''), ('Schau nach, wie das Wetter morgen wird', ''), ('Can you check the weather for tomorrow?', ''), ('Look up the weather in Paris', 'Paris'), ('Schau im Internet nach, wie das Wetter wird', ''), ('Look up the weather in Berlin on the internet', 'Berlin'), ('Schau mal, ob es morgen in Kiel regnet', 'Kiel'), ('Wetter 50667', '50667'), ('Wie ist das Wetter in New York gerade?', 'New York'), ('How is the weather today?', ''), ('Wetter bei mir', ''), ('Brauch ich morgen früh in Ulm ne Jacke?', 'Ulm'), ('Wetter in der Schweiz', 'Schweiz'), ('weather at 6 pm in Dublin', 'Dublin')):
        ok(live.wanted(text, NOW, True)['place'] == place, 'the place in: ' + text + ' → ' + live.wanted(text, NOW, True)['place'])
    ok(live.wanted('Local only: Wetter in Köln', NOW, True) is None and live.wanted('Search the web for weather in Cologne', NOW, False) is None and live.wanted('Task: weather report', NOW, False) is None, 'an order for the web or for the phone alone stays what it is')
    for text in ('Wetter in Köln', 'Wie steht der Bitcoin?', 'Wann spielt Bayern?', 'Was sind die Schlagzeilen?', 'Gab es heute ein Erdbeben?'):
        out = ask(text, online=False)
        ok('requests' not in out and 'Webzugriff ist aus' in out['answer'] and out['origin'] == 'GENESIS live data · web access is off', 'without the web she asks no service and says so: ' + text)
    ok(ask('Wie viel Zucker hat Nutella?', online=False) == {'wanted': True}, 'a book or her model may know this one')
    ok(ask('Wie hoch ist der Eiffelturm?') == {'wanted': False}, 'no live question')
    core = at_home()
    look = lambda text: live.run(core, 'live_ask', {'text': text, 'online': True, 'look': True}, True, NOW)
    ok(look('Wetter in Köln') == {'wanted': True} and look('Vergiss meinen Wetter-Ort') == {'wanted': True} and look('Wer hat gewonnen?') == {'wanted': False} and live.home(core), 'a look changes nothing')


def weather_part():
    section('Weather')
    net = samples.Net(NOW)
    out = says('Wetter in Berlin', 'Gerade sind es 11 °C in Berlin, gefühlt 8 °C, bedeckt.', 'Regenrisiko 75 %, etwa 2,8 mm, vor allem 14–18 Uhr', 'Quellen:\n[1] Open-Meteo, Berlin (Deutschland), Stand 14. Oktober 2026, 10:30 Uhr\nhttps://open-meteo.com/', net=net)
    net = samples.Net(NOW)
    ok('München' in ask('Wetter in 80331', net=net)['answer'] and 'countryCode=DE' in net.asked[0], 'a German postal code: ' + net.asked[0])
    out = ask('Wetter in 50669')
    ok(out['answer'].startswith('Zur Postleitzahl 50669 finde ich keinen Ort.') and 'Raymond' not in str(out), 'the village in Iowa is not meant: %s' % out)
    ok('Tell me' in ask('Weather in 50669', False, core=at_home())['answer'] or 'tell me' in ask('Weather in 50669', False, core=at_home())['answer'], 'the same in English')
    ok('Zürich' in ask('Wetter in 8001')['answer'], 'four digits: Austria or Switzerland, not the first line of the service')
    ok([live.wanted(q, NOW, True)['place'] for q in ('Wetter in 10115 Berlin', 'Wetter in D-50667 Köln morgen', 'Wetter in 8001 Zürich')] == ['Berlin', 'Köln', 'Zürich'], 'a postal code beside a name: the name counts')
    sunday = dt.datetime(2026, 10, 18, 9, 0)
    out = ask('Wetter diese Woche in Berlin', net=samples.Net(sunday))
    ok(len(out['card']['days']) >= 6, 'on a Sunday "this week" looks further than one day: %s' % out['card'].get('days'))
    net = samples.Net(NOW)
    out = ask('Wetter in Berlin', net=net)
    ok(out['origin'] == 'GENESIS live data · Open-Meteo, Berlin (Deutschland)' and len(net.asked) == 2 and 'latitude=52.52&longitude=13.41' in net.asked[1], 'the place, then its weather')
    card = out['card']
    ok(card['kind'] == 'weather' and card['place'] == 'Berlin' and card['temp'] == 11 and card['sign'] == 'cloud' and card['night'] is False and card['up'] == '07:41' and len(card['hours']) == 12 and card['hours'][0]['at'] == '11' and len(card['days']) == 7 and card['days'][0]['name'] == 'Heute' and card['days'][2]['sign'] == 'snow' and json.dumps(card), 'the values of the card: %s' % card)
    says('Brauche ich morgen einen Regenschirm?', 'Nein, morgen brauchst du in Köln keinen Schirm. Regenrisiko 5 %.', core=at_home())
    says('Brauche ich heute einen Regenschirm?', 'Ja, nimm heute in Köln einen Schirm mit: Regen ist wahrscheinlich.', core=at_home())
    says('Do I need an umbrella on Tuesday?', 'A small umbrella could help in Köln on Tuesday, 20 October: rain is possible. Chance of rain 55 %, about 1.2 mm, mostly 10:00–13:00.', german=False, core=at_home())
    says('Schneit es am Freitag?', 'Ja, übermorgen schneit es in Köln wahrscheinlich: etwa 3 cm Neuschnee, vor allem 6–12 Uhr.', core=at_home())
    says('Will it snow tomorrow?', 'No, no snow is expected in Köln tomorrow.', german=False, core=at_home())
    says('Gibt es am Samstag Gewitter?', 'Ja, am Samstag, 17. Oktober sind in Köln Gewitter möglich, vor allem 16–20 Uhr.', core=at_home())
    says('Regnet es heute Nachmittag in München?', 'Ja, heute Nachmittag ist in München Regen wahrscheinlich.')
    says('Will it rain tonight?', 'Yes, rain is likely in Köln tonight.', german=False, core=at_home())
    says('Wie windig ist es am Samstag?', 'Wind bis 34 km/h aus Südwesten, Böen bis 80 km/h', core=at_home())
    says('Wann geht heute die Sonne unter?', 'Sonnenaufgang um 7:41 Uhr, Sonnenuntergang um 18:36 Uhr. Der Tag dauert 10 Std. 55 Min.', core=at_home())
    says('Wetter um 15 Uhr', 'Heute um 15 Uhr in Köln: 8 °C, leichter Regen, Regenrisiko 75 %, Wind 13 km/h.', core=at_home())
    says('Brauche ich heute eine Jacke?', 'Gefühlt sind es im kältesten Moment 1 °C, ich würde also eine warme, regenfeste Jacke, Handschuhe und Mütze mitnehmen.', core=at_home())
    says('Wetter nächste Woche', '• Mo 19.10.: 7 bis 14 °C, bedeckt (Regen 15 %)', '• So 25.10.', core=at_home())
    says('Hat es gestern geregnet?', 'Gestern in Köln: 5 bis 12 °C, bedeckt; kein Regen.', core=at_home())
    says('Wetter in Libreville', 'in Libreville')                              # the service leaves out a latitude of 0
    says('Wetter in Italien', 'in Italien (Mitte des Landes)')
    says('Wetter am 24.12. in Köln', 'nur von vorgestern bis in 15 Tagen')
    says('UV-Index morgen', 'UV-Index bis 2 (niedrig: kein Schutz nötig)', core=at_home())
    says('Luftqualität', 'Die Luft in Köln ist gerade ordentlich: europäischer Luftqualitätsindex 34', 'Feinstaub PM2,5: 9,8, PM10: 17', core=at_home())
    says('Pollenflug heute', 'kaum Pollen', core=at_home())
    says('Pollenflug heute', 'Gräser mittel (18)', core=at_home(), net=samples.Net(dt.datetime(2026, 6, 10, 9)))
    says('Pollenflug heute', 'Birke stark (230)', core=at_home(), net=samples.Net(dt.datetime(2026, 4, 10, 9)))
    says('pollen count in New York', 'The service has no pollen numbers for New York now.', german=False)
    out = says('Wetter in Hintertupfingen', 'Den Ort „Hintertupfingen“ finde ich nicht.')
    ok(out['search'] is True and out['origin'] == 'GENESIS live data · Open-Meteo · nothing found', 'an unknown place: the web search is offered')
    says('Wie wird das Wetter?', 'Für welchen Ort?', '„Mein Ort ist Köln.“')
    core = at_home()
    says('Wie wird das Wetter morgen in Berlin?', 'Morgen in Berlin: 3 bis 13 °C', core=core)
    says('und am Freitag?', 'Übermorgen in Berlin: -3 bis 1 °C, Schneefall', core=core, keep=True)
    says('und in Leipzig?', 'Übermorgen in Leipzig: -3 bis 1 °C', core=core, keep=True)
    says('and tomorrow?', 'Tomorrow in Leipzig', german=False, core=core, keep=True)
    live._last['at'] -= 601
    ok(ask('und morgen?', core=core, keep=True) == {'wanted': False}, 'after ten minutes a follow-up begins anew')
    night = samples.Net(dt.datetime(2026, 10, 14, 23, 20))
    out = says('Wie ist das Wetter?', 'Gerade sind es', core=at_home(), net=night)
    ok(ask('Wetter in Köln')['card']['ahead'] is False and ask('Wetter morgen in Köln')['card']['ahead'] is True and ask('Wetter in Köln diese Woche')['card']['ahead'] is True, 'the card begins with the hours or with the days')
    ok('Rest des Tages' not in out['answer'] and out['card']['night'] is True and out['card']['hours'][0]['at'] == '00', 'late in the evening')
    section('The place the owner names once')
    core, net = Core(), samples.Net(NOW)
    says('Mein Ort ist Köln', 'Gemerkt: Dein Ort ist Köln (Nordrhein-Westfalen, Deutschland).', core=core, net=net)
    ok(core.saved['live_place78'].startswith('sealed:') and 'Köln' not in core.saved['live_place78'], 'the place is kept sealed')
    ok(live.run(core, 'live_place', {}, True) == {'place': 'Köln'}, 'the screen can show it')
    says('Was ist mein Ort?', 'Dein Ort ist Köln.', core=core)
    ok(live.home(core)['lat'] == 50.93 and len(str(live.home(core)['lon'])) <= 5, 'only a rounded position')
    says('Vergiss meinen Ort', 'Deinen Ort kenne ich nicht mehr.', core=core)
    ok(live.home(core) is None and core.saved['live_place78'] == '', 'forgotten')
    for text in ('My place is Cologne', 'my home town is cologne.', 'Setze meinen Ort auf Köln', 'Merk dir: mein Wohnort ist Köln!'):
        core = Core()
        ask(text, core=core)
        ok(live.home(core) and live.home(core)['name'] == 'Köln', text)
    for text in ('Mein Ort ist schön und ruhig, ich mag ihn', 'my place is a mess', 'mein Name ist Max'):
        core = Core()
        ask(text, core=core)
        ok(live.home(core) is None, 'no place: ' + text)
    says('Mein Ort ist Köln', 'Der Webzugriff ist aus', online=False)
    core = at_home()
    says('Mein Ort ist Berlin', 'Die Ortssuche antwortet gerade nicht', core=core, net=samples.Net(NOW, down=['geocoding-api.open-meteo.com']))
    ok(live.home(core)['name'] == 'Köln', 'a silent service does not delete the place')


def money():
    section('Currencies and coins')
    net = samples.Net(NOW)
    says('Wie viel sind 100 Dollar in Euro?', '100 US-Dollar sind 86,53 Euro. Der Kurs: 1 USD = 0,8653 EUR (-0,10 % zum Handelstag davor).', 'Referenzkurs der Europäischen Zentralbank vom Dienstag, 13. Oktober 2026', net=net)
    ok(net.asked == ['https://api.frankfurter.dev/v2/rates?base=USD&quotes=EUR&from=2026-10-05&providers=ECB'], 'the address: %s' % net.asked)
    says('How many yen do I get for 100 euros?', '100 euros are 17,950.93 yen', 'The rate: 1 EUR = 179.51 JPY', german=False)
    says('Was sind 5000 Yen?', '5.000 Yen sind 27,90 Euro. Der Kurs: 100 JPY = 0,5580 EUR')
    says('20 ägyptische Pfund in Euro', '20 Ägyptische Pfund sind 0,36 Euro', 'Mittlerer Kurs mehrerer Zentralbanken')
    says('Was kostet ein Bitcoin?', 'Ein Bitcoin kostet gerade 89.765 Euro.', 'Coinbase, Stand 14. Oktober 2026, 10:37 Uhr')
    says('Wie viel ist 0,5 Bitcoin in Euro wert?', '0,5 Bitcoin sind 44.882,71 Euro (1 Bitcoin = 89.765 Euro)')
    says('Wie viel Bitcoin bekomme ich für 1000 Euro?', '1.000 Euro sind 0,011140 Bitcoin')
    says('bitcoin price in dollars', 'One Bitcoin costs 103,841 US dollars right now.', german=False)
    out = says('Dollarkurs', 'Frankfurter / Coinbase antwortet gerade nicht, deshalb habe ich keine genauen Zahlen.', net=samples.Net(NOW, down=['api.frankfurter.dev']))
    ok(out['failed'] and out['search'] and not re.search(r'\d', out['answer']), 'no number when the service is silent')
    ok(ask('Was sind 5 Rubel?', net=samples.Net(NOW, body={'api.frankfurter.dev': []}))['failed'], 'no rate: no number')
    pair = lambda **row: samples.Net(NOW, body={'/v2/prices/BTC-EUR/spot': {'data': row}})
    ok('89.765' in ask('Wie steht der Bitcoin?', net=pair(amount='89765.43', currency='EUR'))['answer'], 'a price without the name of the coin: the address has named it')
    ok(ask('Wie steht der Bitcoin?', net=pair(amount='89765.43', base='ETH', currency='EUR')).get('failed') and ask('Wie steht der Bitcoin?', net=pair(amount='89765.43', base='BTC', currency='USD')).get('failed'), 'the price of another coin or in other money is no answer')


def holidays():
    section('Holidays and days until')
    says('Wie viele Tage noch bis Weihnachten?', 'Noch 71 Tage (10 Wochen und 1 Tag): Heiligabend ist am Donnerstag, 24. Dezember 2026.', online=False)
    says('How many days until Christmas?', 'Still 72 days (10 weeks and 2 days): Christmas Day is on Friday, 25 December 2026.', german=False, online=False)
    says('Wann ist Ostern?', 'Ostersonntag ist am Sonntag, 28. März 2027, in 165 Tagen.')
    says('Wann ist nächstes Jahr Ostern?', '28. März 2027')
    says('Wann ist Ostern 2028?', 'Sonntag, 16. April 2028')
    says('Wie viele Tage bis zum 1. Dezember?', 'Bis Dienstag, 1. Dezember 2026: 48 Tage (6 Wochen und 6 Tage).')
    says('Wie lange noch bis Weihnachten?', 'Heiligabend ist am Donnerstag, 24. Dezember 2026, heute.', net=samples.Net(dt.datetime(2026, 12, 24, 9)))
    says('Wie lange noch bis Weihnachten?', 'Noch 363 Tage (51 Wochen und 6 Tage): Heiligabend ist am Freitag, 24. Dezember 2027.', net=samples.Net(dt.datetime(2026, 12, 26, 9)))
    says('Wann ist der nächste Feiertag?', 'Der nächste Feiertag in Deutschland ist Weihnachtstag am Freitag, 25. Dezember 2026, in 72 Tagen.', 'Nur in manchen Bundesländern davor: Reformationstag am Samstag, 31. Oktober (Brandenburg')
    says('Ist morgen ein Feiertag?', 'Nein, morgen ist kein Feiertag in Deutschland.')
    says('Ist am 31. Oktober ein Feiertag?', 'nur in manchen Bundesländern ein Feiertag: Reformationstag')
    says('Is 31 October a public holiday in Saxony?', 'Yes. Saturday, 31 October is a public holiday in Saxony: Reformation Day.', german=False)
    says('Ist am 1. November ein Feiertag?', 'Ja. Am Sonntag, 1. November ist ein Feiertag in Nordrhein-Westfalen: Allerheiligen.', core=at_home())
    says('Ist Fronleichnam in Berlin ein Feiertag?', 'Nein, am Donnerstag, 27. Mai 2027 ist kein Feiertag in Berlin.')
    says('Welche Feiertage gibt es 2027 in Bayern?', 'Feiertage in Bayern 2027:\n• Freitag, 1. Januar: Neujahr\n• Mittwoch, 6. Januar: Heilige Drei Könige')
    says('Wann ist der nächste Feiertag in Österreich?', 'Der nächste Feiertag in Österreich ist Nationalfeiertag am Montag, 26. Oktober 2026, in 12 Tagen.')
    says('Wann sind Herbstferien in Hessen?', 'Herbstferien in Hessen: Montag, 5. Oktober bis Samstag, 17. Oktober 2026 (gerade jetzt).')
    says('When are the summer holidays in Hesse?', 'Summer Holidays in Hesse: Monday, 28 June to Friday, 6 August 2027 (in 257 days).', german=False)
    says('Wann sind Sommerferien?', 'Die Schulferien sind in jedem Bundesland anders.')
    says('Sind in Hessen gerade Ferien?', 'Heute: ja, Herbstferien in Hessen')
    for region, code in (('Sachsen', 'DE-SN'), ('Sachsen-Anhalt', 'DE-ST'), ('Bavaria', 'DE-BY'), ('Nordrhein-Westfalen', 'DE-NW'), ('Baden-Württemberg', 'DE-BW'), ('Tirol', '')):
        ok(live._state_of({'region': region, 'code': 'DE'}) == code, 'the state of ' + region)


def football():
    section('Football')
    net = samples.Net(NOW)
    says('Wann spielt Bayern?', 'Das nächste Spiel: FC Bayern München – Borussia Dortmund, am Samstag, 17. Oktober um 15:30 Uhr (1. Bundesliga, 7. Spieltag).', 'Das letzte Spiel: FC Bayern München – Eintracht Frankfurt 4:1 (Halbzeit 2:0), am Samstag, 3. Oktober (1. Bundesliga).', net=net)
    ok([u.rsplit('.de/', 1)[1] for u in net.asked] == ['getavailableteams/bl1/2026', 'getavailableteams/bl2/2026', 'getavailableteams/bl3/2026', 'getmatchesbyteamid/40/8/10'], 'the addresses: %s' % net.asked)
    says('Did Dortmund win?', 'The last match: Borussia Dortmund – Bayer 04 Leverkusen 2:2 (half-time 1:1), on Saturday, 3 October (Bundesliga).', german=False)
    out = says('Spielt Schalke heute?', 'Nein, FC Schalke 04 hat heute kein Spiel. Das nächste: FC Schalke 04 – FC Bayern München, am Dienstag, 27. Oktober um 18:00 Uhr (DFB-Pokal, 2. Runde).')
    ok('Tippspiel' not in out['answer'], 'the copy in a private league is not named')
    says('Bundesliga Tabelle', '1. Bundesliga, Tabelle nach 6 Spielen:\n1. FC Bayern München · 18 P. · 21:4\n2. Borussia Dortmund')
    says('Auf welchem Platz steht Dortmund?', 'Borussia Dortmund steht in der 1. Bundesliga auf Platz 2: 17 Punkte aus 6 Spielen, 20:5 Tore. Erster ist FC Bayern München mit 18 Punkten.')
    says('Bundesliga Ergebnisse', '1. Bundesliga, 6. Spieltag:', '• 1. FC Köln – Hamburger SV 0:1 (Halbzeit 0:0), am Sonntag, 4. Oktober')
    says('Welche Bundesliga-Spiele sind am Samstag?', '7. Spieltag', 'VfB Stuttgart – SC Freiburg, am Samstag, 17. Oktober um 18:30 Uhr')
    says('DFB cup matches', 'DFB Cup, round 2:', 'Borussia Dortmund – Eintracht Frankfurt, on Wednesday, 28 October at 20:45', german=False)
    says('Wann spielt Preußen Münster?', 'Diesen Verein finde ich in dieser Saison nicht')
    live_net = samples.Net(dt.datetime(2026, 10, 17, 16, 25))
    says('Wie steht es bei Bayern?', "Gerade läuft: FC Bayern München – Borussia Dortmund 2:1, läuft seit 15:30 Uhr (1:0 Beispiel, A. 12'; 1:1 Muster, B. 31'; 2:1 Beispiel, A. 44').", 'Stand 17. Oktober 2026, 16:25 Uhr', net=live_net)
    says('Bundesliga scores', 'running since 15:30, no goal entered yet', german=False, net=samples.Net(dt.datetime(2026, 10, 17, 15, 41)))
    cup = samples.Net(NOW).match(40, dt.datetime(2026, 10, 7, 20, 45), 40, 7, (1, 1), (0, 1), league='dfb', group='2. Runde')
    cup['matchResults'].append({'resultID': 9, 'resultName': 'nach Elfmeterschießen', 'pointsTeam1': 5, 'pointsTeam2': 4, 'resultOrderID': 4, 'resultTypeID': 5, 'resultDescription': 'x'})
    says('Wie hat Bayern gespielt?', '5:4 nach Elfmeterschießen (Halbzeit 0:1)', net=samples.Net(NOW, body={'getmatchesbyteamid': [cup]}))
    women = samples.Net(NOW).match(41, dt.datetime(2026, 10, 13, 20, 45), 40, 7, (9, 9))
    women['leagueName'] = 'Frauen-Bundesliga 2026/2027'
    ok('9:9' not in ask('Wie hat Bayern gespielt?', net=samples.Net(NOW, body={'getmatchesbyteamid': [women] + samples.Net(NOW).games()}))['answer'], 'another league with the same club')
    ok(live.wanted('Wann spielt Bayern?', dt.datetime(2027, 3, 1), True)['season'] == 2026 and live.wanted('Wann spielt Bayern?', dt.datetime(2027, 7, 20), True)['season'] == 2027, 'the season begins in July')


def news():
    section('News')
    out = says('Nachrichten', 'Nachrichten:\n• Bundestag stimmt über Haushalt ab (vor 12 Min.) [1]', '• Klimagipfel ringt um Abschlusstext (vor 45 Min.) [4]', '[4] Deutsche Welle: Klimagipfel ringt um Abschlusstext\nhttps://www.dw.com/de/klimagipfel/a-1000001', 'Lage am Vormittag: "Es wird knapp"')
    ok('at_medium' not in ask('latest news', german=False)['answer'] and 'https://www.bbc.com/news/articles/c1\n' in ask('latest news', german=False)['answer'], 'the marks for counting readers are taken off the addresses')
    says('Technik-Nachrichten', 'Browser & Datenschutz: Was sich ändert', 'https://www.heise.de/news/Browser-2.html')
    says('Gibt es Nachrichten über den Klimagipfel?', 'Nachrichten über Klimagipfel:\n• Klimagipfel ringt')
    out = says('Nachrichten über Einhörner', 'Keine der aktuellen Schlagzeilen von tagesschau / Deutsche Welle / heise online spricht über „Einhörner“.')
    ok(out['search'], 'then the web search is offered')
    says('Nachrichten', 'Deutsche Welle', net=samples.Net(NOW, down=['www.tagesschau.de']))
    ok(ask('Nachrichten', net=samples.Net(NOW, down=['www.tagesschau.de', 'rss.dw.com']))['failed'], 'both silent')
    evil = '<rss><channel><item><title><![CDATA[<b>Titel</b> &amp;lt;script&amp;gt;]]></title><link>javascript:alert(1)</link></item><item><title>Gut</title><link>http://x.example/a?utm_source=y&amp;id=3</link><pubDate>Unsinn</pubDate></item><!ENTITY a "b"><item><title>&a;</title><link>https://x.example/ b</link></item></channel></rss>'
    ok(facts.feed(evil) == [{'title': 'Gut', 'text': '', 'url': 'https://x.example/a?id=3', 'at': None}], 'only plain web addresses: %s' % facts.feed(evil))
    for text, utc in (('Sat, 26 Dec 2026 14:05:00 +0100', '2026-12-26 13:05:00'), ('Sat, 26 Dec 2026 14:05:00 GMT', '2026-12-26 14:05:00'), ('2026-12-26T14:05:00+01:00', '2026-12-26 13:05:00'), ('2026-12-26T14:05:00Z', '2026-12-26 14:05:00'), ('Sat, 26 Dec 2026 14:05:00 -0530', '2026-12-26 19:35:00'), ('gestern', 'None'), ('99 Dec 2026 14:05', 'None')):
        ok(str(facts._when(text)) == utc, text + ' → %s' % facts._when(text))


def food():
    ok(live.wanted('Welche Zutaten hat Haferdrink von Oatly?', NOW, True)['name'] == 'Haferdrink Oatly', 'maker and product')
    section('Food')
    says('Wie viel Zucker ist in Nutella?', 'Nutella je 100 g: Zucker 56 g. Das sind etwa 19 Stück Würfelzucker zu 3 g.', 'Freiwillige haben das von der Packung abgeschrieben', 'https://world.openfoodfacts.org/product/3017620422003')
    says('3017620422003', 'Energie 539 kcal, Zucker 56 g, Fett 31 g, davon gesättigt 10,6 g, Kohlenhydrate 58 g, Eiweiß 6,3 g, Salz 0,1 g. Nutri-Score: E.')
    says('nutrition facts for skyr', 'Skyr Natur (Milchwerk) per 100 g: energy 62 kcal, sugar 4 g', german=False)
    says('Is Nutella vegan?', 'By its ingredients it is not vegan.', german=False)
    says('Ist Haferdrink Bio vegan?', 'Nach seinen Zutaten ist es vegan. Zutaten: Wasser, Hafer (11 %), Salz.')
    says('Nährwerte von Haferdrink Bio', 'je 100 ml: Energie 45 kcal')
    out = says('Wie viele Kalorien hat eine Dattel?', 'Open Food Facts kennt kein Produkt zu „Dattel“.')
    ok(out['search'], 'then the web search is offered')
    says('Barcode 1234567890123', 'kennt kein Produkt zu „1234567890123“')
    ok('42 kcal' in ask('Wie viele Kalorien hat Fritz-Cola?')['answer'] and '0,2 kcal' in ask('Wie viele Kalorien hat Fritz-Cola Zero?')['answer'], 'the kind without sugar only when it was asked for: ' + ask('Wie viele Kalorien hat Fritz-Cola?')['answer'])
    for q, german, part in (('Wie viel Zucker hat Nutella?', True, 'Open Food Facts beantwortet die Suche nach einem Namen gerade nicht. Oft geht sie dort nur mit einem Konto. Nenne mir die Nummer unter dem Strichcode'),
                            ('How much sugar is in Nutella?', False, 'Give me the number under the barcode of the package')):
        out = ask(q, german, net=samples.Net(NOW, down=['world.openfoodfacts.org']))
        ok(part in out['answer'] and out['failed'] and out['origin'].endswith('· no answer'), 'the search by name is closed: she names the way that is open: %s' % out)
    ok('Strichcode' not in ask('Barcode 3017620422003', net=samples.Net(NOW, down=['world.openfoodfacts.org']))['answer'], 'and a number that finds no service gets no such advice')
    for q in ('What is in the food with the bar code 3017620422003?', 'Bar-code 3017620422003', 'EAN 3017620422003', 'Strich-Code 3017620422003'):
        ok((live.wanted(q, NOW, False) or {}).get('code') == '3017620422003', 'a number in any words: ' + q)
    ok(live.wanted('How do bar codes work?', NOW, False) is None and live.wanted('Fix the code 3017620422003', NOW, False) is None, 'but no question about bar codes, and no program')
    ok('999' not in ask('Wie viel Zucker hat Skyr Erdbeere?')['answer'], 'an impossible number is not said')


def quakes():
    section('Earthquakes')
    says('Letzte Erdbeben', 'Stärkstes Erdbeben weltweit in den letzten 7 Tagen: Stärke 7,1, 117 km südsüdöstlich von Hachinohe, Japan, gestern um 4:37 Uhr (Tiefe 41 km). Dazu gab es eine Tsunami-Meldung.', 'Stärke 4,7, 12 km westlich von Yıldızeli, Türkei', 'Insgesamt 7 Beben ab Stärke 4,5.')
    says('Was there an earthquake yesterday?', 'Strongest earthquake worldwide yesterday: magnitude 7.1, 117 km SSE of Hachinohe, Japan', german=False)
    says('Gab es ein Erdbeben in Portugal?', 'In den letzten 7 Tagen ist in Portugal kein Erdbeben verzeichnet.', 'USGS nennt Beben außerhalb der USA meist erst ab Stärke 4,5; schwächere können fehlen.')
    net = samples.Net(NOW)
    says('Gab es ein Erdbeben bei uns?', 'im Umkreis von 400 km um Köln in den letzten 30 Tagen: Stärke 2,9', core=at_home(), net=net)
    ok('latitude=50.9&longitude=7.0' in net.asked[0], 'the position goes out rounded to about ten kilometres: ' + net.asked[0])
    says('Gab es ein Erdbeben in Deutschland?', 'in Deutschland und ringsum')
    says('earthquake in California', 'magnitude 2.7, 7 km NW of The Geysers, CA', german=False)
    ok('Quarry' not in ask('Letzte Erdbeben')['answer'], 'a blast in a quarry is no earthquake')


SAMPLE = ('Wetter in Berlin', 'Brauche ich morgen in Köln einen Schirm?', 'Wetter in Köln nächste Woche', 'Schneit es am Freitag in Köln?', 'Luftqualität in Köln', 'Pollenflug in Köln', '100 Dollar in Euro', 'Bitcoin Kurs', 'Wann ist der nächste Feiertag?', 'Welche Feiertage gibt es 2027?', 'Wann sind Herbstferien in Hessen?', 'Wann spielt Bayern?',
          'Bundesliga Tabelle', 'Auf welchem Platz steht Dortmund?', 'Bundesliga Ergebnisse', 'DFB-Pokal Spiele', 'Nachrichten', 'Nachrichten über Erdbeben', 'Wie viel Zucker ist in Nutella?', 'Zutaten von Nutella', 'Nährwerte von Skyr', 'Letzte Erdbeben', 'Erdbeben in Japan')


def broken():
    section('Services that are silent, slow, wrong or hostile')
    for text in SAMPLE:
        for body in (None, '', 'null', '[]', '{}', '7', '"x"', '<html><body>Bad gateway</body></html>', '{"error":true,"reason":"x"}', '{"message":"not found"}', '[null]', '[[]]', '{"results":[null]}', '{"features":[1,null,{}]}', '{"products":[1]}', '{"data":[]}', '[' * 3000):
            hosts = {h: body for h in live.HOSTS if h != 'geocoding-api.open-meteo.com'}
            out = ask(text, net=samples.Net(NOW, broken=hosts))
            ok(isinstance(out.get('answer'), str) and out['answer'] and not re.search(r'\bNone\b(?! of the)|\bnan\b|Traceback', out['answer']), '%s with %r → %s' % (text, str(body)[:30], out))
    ok(ask('Wetter in Berlin', net=samples.Net(NOW, down=['geocoding-api.open-meteo.com']))['failed'], 'the place search is silent')
    chance = random.Random(78)
    odd = (None, True, -1, 0, 1e308, -1e308, 10 ** 30, '', 'x' * 400, '2026-13-45', '\u202e', [], {}, [None], {'a': None}, 'NaN', '-5')

    def spoil(node, rate):
        if chance.random() < rate:
            return chance.choice(odd)
        if isinstance(node, dict):
            return {k: spoil(v, rate) for k, v in node.items() if chance.random() > rate / 3}
        if isinstance(node, list):
            return [spoil(v, rate) for v in node][:chance.randrange(1, 400) if chance.random() < 0.2 else None]
        return node

    class Bad(samples.Net):
        def fetch(self, url):
            body = super().fetch(url)
            if body is None or not body.startswith(('{', '[')):
                return body if body is None or chance.random() < 0.3 else ''.join(c for c in body if chance.random() > 0.01)
            return json.dumps(spoil(json.loads(body), rate)) if 'geocoding' not in url or chance.random() < 0.5 else body

    count, begin = 0, time.monotonic()
    for turn in range(1200):
        rate = chance.choice((0.002, 0.01, 0.05, 0.3))
        text = chance.choice(SAMPLE)
        try:
            out = ask(text, chance.random() < 0.5, net=Bad(NOW))
        except AssertionError:
            raise
        except Exception as problem:
            raise AssertionError('%s with spoiled answers: %r' % (text, problem)) from problem
        assert 'problem' not in out, 'the safety net caught %s: %s' % (out['problem'], text)
        assert isinstance(out.get('answer'), str) and out['answer'] and not re.search(r'\bNone\b(?! of the)|\bnan\b|\binf\b|\[\]|\{', out['answer']), (text, out)
        count += 1
    ok(count == 1200 and time.monotonic() - begin < 60, '1,200 spoiled answers without a fault')
    try:
        live.run(Core(), 'live_next', {'job': {'kind': 'unknown'}, 'got': {}}, True, NOW)
        ok(False, 'an unknown job')
    except ValueError:
        ok(True, 'an unknown job')


def bridge():
    section('Through the bridge of the app, with the real store')
    import native_bridge as b
    folder = pathlib.Path(tempfile.mkdtemp(prefix='live78-'))
    b.configure(folder)
    call = lambda command, **data: json.loads(b.dispatch(command, json.dumps(data)))
    word = 'live data ' + os.urandom(6).hex()
    ok('error' in call('live_ask', text='Wetter in Köln', online=True), 'nothing before the owner has unlocked her')
    ok('error' not in call('create', password=word, confirm=word), 'a new installation')
    b.set_language('de')
    b._core.put_setting('online', '1')
    net = samples.Net(dt.datetime.now())

    def whole(text):
        out, got = call('live_ask', text=text, online=True), {}
        while 'requests' in out:
            for r in out['requests']:
                got[r['name']] = net.fetch(r['url'])
            out = call('live_next', job=out['job'], got=got)
        return out

    out = whole('Mein Ort ist Köln')
    ok('Köln' in out['answer'] and call('live_place') == {'place': 'Köln'}, 'the place is known: %s' % out)
    store = b''.join(p.read_bytes() for p in folder.rglob('*') if p.is_file())
    ok(b'live_place78' in store and 'Köln'.encode() not in store and b'50.93' not in store, 'it lies sealed in the store')
    out = whole('Wetter morgen')
    ok(out['card']['place'] == 'Köln' and 'Köln: 3' in out['answer'] and '13 °C' in out['answer'], 'the weather at home: %s' % out['answer'])
    ok(call('live_ask', text='Wie hoch ist der Eiffelturm?', online=True) == {'wanted': False}, 'no live question')
    kept = call('record_chat', text='Wetter morgen', answer=out['answer'], kind='tool', tool_origin=out['origin'], stopped=False, model='', runtime=None, problem='')
    last = kept['history'][-1]
    ok(last['origin'] == 'Local tool · GENESIS live data · Open-Meteo', 'it stands in the chat with its origin: %s' % last['origin'])
    turn = {'incomplete': False, 'problem': '', 'question': 'Wetter morgen', 'answer': last['answer'], 'origin': last['origin']}
    ok(b._context_eligible(turn) and not b._context_eligible({**turn, 'answer': 'x' * 901}), 'a short answer helps with the next question, a long list does not')
    for line in YES.splitlines():                                     # no other tool takes them: the main window looks after "ask" whether a service knows it
        kind, lang, text = line.split('|', 2)
        b.set_language(lang)
        r = call('ask', text=text)
        # A feast that the calendar gives needs no service: she works the day out herself, with and without the web.
        ok(r.get('needs_model') or r.get('research_action') == 'search' or kind == 'holidays' and r.get('origin') == 'Local exact answer', 'another tool answers %s: %s' % (text, str(r)[:200]))
    b.set_language('de')
    can = call('ask', text='Was kannst du?')['answer']
    ok('Genaue Live-Daten direkt bei der Quelle' in can and 'noch ist keins geladen: Einstellungen → Plugins → Bücher' in can and 'Web an sein' not in can, 'she names both abilities: %s' % can[:900])
    b._core.put_setting('online', '0')
    ok('dafür muss das Web an sein' in call('ask', text='Was kannst du?')['answer'], 'and says that the web is off')
    out = call('live_ask', text='Wetter in Köln', online=True)
    ok('requests' not in out and 'Webzugriff ist aus' in out['answer'], 'web access off in the settings: no address, whatever the app says')
    ok(call('live_ask', text='Wie viel Zucker hat Nutella?', online=True) == {'wanted': True} and 'Tage' in call('live_ask', text='Wie viele Tage bis Weihnachten?', online=True)['answer'], 'a book may know the first, the phone the second')
    ok(call('live_place', forget=True) == {'place': ''}, 'forgotten')
    call('lock')
    ok('error' in call('live_ask', text='Wetter in Köln', online=True), 'locked: nothing')


def app():
    section('What the app needs for it')
    java = (ROOT / 'app/src/main/java/org/genesis/preview/LiveData.java')
    bridge = (ROOT / 'app/src/main/python/native_bridge.py').read_text(encoding='utf-8')
    ok(tuple(re.findall(r"'(\w+)'", re.search(r'^_LIVE=\((.*?)\)', bridge, re.M)[1])) == live.COMMANDS, 'the bridge knows exactly the commands of the module')
    source = java.read_text(encoding='utf-8')
    ok(set(re.findall(r'"([a-z0-9-]+(?:\.[a-z0-9-]+)+)"', re.search(r'HOSTS\s*=.*?;', source, re.S)[0])) == set(live.HOSTS), 'Java opens exactly the hosts of the module')
    rights = (ROOT / 'app/src/main/assets/licences/knowledge.txt').read_text(encoding='utf-8')
    ok(all(h in rights for h in live.HOSTS) and 'Gregory Szorc' in rights and 'Zstandard' in rights, 'the licences name every service and the unpacker')
    for name in ('native_live', 'native_livefacts', 'native_liveweather', 'native_livetime'):
        text = (ROOT / ('app/src/main/python/%s.py' % name)).read_text(encoding='utf-8')
        ok(not re.search(r'^\s*(?:import|from)\s+(?:socket|ssl|urllib\.request|http|requests)', text, re.M), name + ' opens no connection itself')
        for url in re.findall(r"https://([a-z0-9.-]+)/", text):
            ok(url in live.HOSTS or url in ('open-meteo.com', 'www.coinbase.com', 'frankfurter.dev', 'www.openholidaysapi.org', 'www.openligadb.de'), 'a known address: ' + url)
    screen = (ROOT / 'app/src/main/java/org/genesis/preview/LiveScreen.java').read_text(encoding='utf-8')
    tries = re.findall(r'\{R\.drawable\.\w+, "(.*?)", "(.*?)"\}', screen)
    ok([[(live.wanted(q, NOW, lang) or {}).get('kind') for lang, q in ((False, en), (True, de))] for en, de in tries] == [[kind] * 2 for kind in ('weather', 'money', 'holidays', 'football', 'news', 'food', 'quakes')], 'one example for each kind on the page')
    for en, de in tries:
        for lang, q in ((False, en), (True, de)):
            out = ask(q, lang, core=at_home())
            ok(out.get('answer') and not out.get('failed') and not out.get('problem'), 'the example works: %s → %s' % (q, out))
    ok(live._SET.match('Mein Ort ist Köln') and live._SET.match('My place is Bad Homburg') and live._SET.match('Mein Ort ist 50667'), 'the page names the place in the words of the chat')


PARTS = {'days': days, 'questions': questions, 'weather': weather_part, 'money': money, 'holidays': holidays, 'football': football, 'news': news, 'food': food, 'quakes': quakes, 'broken': broken, 'bridge': bridge, 'app': app}
if __name__ == '__main__':
    for name in sys.argv[1:] or PARTS:
        PARTS[name]()
    print(passed, 'checks of the live data passed')
