"""Makes books78.zip: two small books in the ZIM format, written by the official library (libzim), for update78_books_test.py.
The texts are our own; the pages look like the pages Kiwix makes from Wikipedia (facts box, hidden parts, references, navigation).
Run by hand, where the package libzim is installed: python3.11 host-tests/books78_make.py"""
import html, pathlib, tempfile, zipfile
from libzim.writer import Compression, Creator, Hint, Item, StringProvider

E = html.escape


class Page(Item):
    def __init__(self, path, title, content, mime='text/html', front=True):
        super().__init__()
        self.p, self.t, self.c, self.m, self.f = path, title, content, mime, front

    def get_path(self): return self.p
    def get_title(self): return self.t
    def get_mimetype(self): return self.m
    def get_contentprovider(self): return StringProvider(self.c)
    def get_hints(self): return {Hint.FRONT_ARTICLE: self.f}


def page(title, text, facts=(), german=True, links=()):
    """text: paragraphs; "## " a chapter, "* " a line of a list, "|a|b|" a row of a table."""
    out, chapter, rows, items = [], False, [], []

    def close():
        if items:
            out.append('<ul>' + ''.join(items) + '</ul>'); items.clear()
        if rows:
            out.append('<table class="wikitable"><tbody>' + ''.join(rows) + '</tbody></table>'); rows.clear()
    for line in (l.strip() for l in text.strip().split('\n')):
        if line.startswith('* '):
            items.append('<li>%s</li>' % line[2:])
        elif line.startswith('|'):
            cells = line.strip('|').split('|')
            rows.append('<tr>' + ''.join('<%s>%s</%s>' % ('td' if rows else 'th', c.strip(), 'td' if rows else 'th') for c in cells) + '</tr>')
        else:
            close()
            if line.startswith('## '):
                out.append(('</details>' if chapter else '') + '<details data-level="2" open=""><summary class="section-heading"><h2 id="%s">%s</h2></summary>' % (E(line[3:]), E(line[3:]))); chapter = True
            elif line:
                out.append('<p>%s</p>' % line)
    close()
    if chapter:
        out.append('</details>')
    box = ''.join('<tr><th scope="row" class="infobox-label">%s</th><td class="infobox-data">%s</td></tr>' % (E(a), b) for a, b in facts)
    more = ''.join('<li><a href="%s" title="%s">%s</a></li>' % (E(l), E(l.replace('_', ' ')), E(l.replace('_', ' '))) for l in links)
    return ('<!DOCTYPE html>\n<html class="client-js"><head><meta charset="UTF-8"><title>%s</title><style>.x{color:red}</style><script>var hidden="Never read this.";</script></head>'
            '<body class="mediawiki"><div id="content" class="mw-body"><div class="mw-parser-output"><h1 id="firstHeading">%s</h1>'
            '<div class="noprint navigation-not-searchable">Navigation: Never read this.</div>%s%s%s'
            '<details open=""><summary class="section-heading"><h2>%s</h2></summary><ol class="references"><li><span class="reference-text">Never read this source.</span></li></ol></details>'
            '</div><!--htdig_noindex--><div>This article is issued from <a href="https://%s.wikipedia.org/wiki/">Wikipedia</a>.</div><!--/htdig_noindex--></div></body></html>') % (
        E(title), E(title), '<table class="infobox vcard"><tbody><tr><th colspan="2" class="infobox-above">%s</th></tr>%s</tbody></table>' % (E(title), box) if box else '',
        ''.join(out), '<ul>%s</ul>' % more if more else '', 'Einzelnachweise' if german else 'References', 'de' if german else 'en')


DE = {
    'Eiffelturm': page('Eiffelturm', '''Der <b>Eiffelturm</b> (<i>la tour Eiffel</i>) ist ein 330&nbsp;Meter hoher Turm aus Eisen in Paris.<sup class="reference">[1]</sup> Er steht am Ufer der Seine und ist das Wahrzeichen der Stadt.
Der Turm wurde von 1887 bis 1889 für die Weltausstellung gebaut und trägt den Namen von Gustave Eiffel.
## Geschichte
Zuerst sollte der Turm nach 20 Jahren wieder abgebaut werden. Weil er als Sendemast nützlich war, blieb er stehen.
Am 31. März 1889 wurde er eröffnet. Bis 1930 war er das höchste Bauwerk der Welt.
## Aufbau
Der Turm hat drei Plattformen für Besucher. Er wiegt etwa 10.100 Tonnen und besteht aus 18.038 einzelnen Teilen.
* Die erste Plattform liegt auf 57 Metern.
* Die zweite Plattform liegt auf 115 Metern.
* Die dritte Plattform liegt auf 276 Metern.
## Anstrich
Alle sieben Jahre bekommt der Turm neue Farbe, dafür braucht man rund 60 Tonnen.''',
                       (('Höhe', '330 m'), ('Bauzeit', '1887–1889'), ('Architekt', 'Stephen Sauvestre'), ('Baustoff', 'Eisen'), ('Eigentümer', 'Stadt Paris'))),
    'Kölner_Dom': page('Kölner Dom', '''Der <b>Kölner Dom</b> ist eine römisch-katholische Kirche in Köln. Mit 157 Metern Höhe ist er die dritthöchste Kirche der Welt.
Der Bau begann im Jahr 1248 und wurde erst 1880 vollendet.''', (('Höhe', '157,22 m'), ('Baubeginn', '1248'), ('Vollendet', '1880'))),
    'Fernsehturm_Berlin': page('Fernsehturm Berlin', '''Der <b>Berliner Fernsehturm</b> ist mit 368 Metern das höchste Bauwerk Deutschlands. Er steht am Alexanderplatz und wurde 1969 eröffnet.''', (('Höhe', '368 m'), ('Eröffnung', '3. Oktober 1969'))),
    'Zugspitze': page('Zugspitze', '''Die <b>Zugspitze</b> ist der höchste Gipfel des Wettersteingebirges und gleichzeitig Deutschlands höchster Berg. Sie ist 2962 Meter hoch und liegt an der Grenze zu Österreich.
Die erste Besteigung gelang im Jahr 1820.''', (('Höhe', '2962 m'), ('Lage', 'Bayern und Tirol'))),
    'Feldberg_(Berg_im_Schwarzwald)': page('Feldberg (Berg im Schwarzwald)', '''Der <b>Feldberg</b> ist mit 1493 Metern der höchste Berg in Baden-Württemberg. Viele Berge im Schwarzwald sieht man von ihm aus; Deutschland hat höhere Berge nur in den Alpen.'''),
    'Brocken': page('Brocken', '''Der <b>Brocken</b> ist mit 1141 Metern der höchste Berg im Harz und in ganz Norddeutschland. Auf dem Berg liegt oft Schnee, wenn in Deutschland sonst keiner mehr liegt.'''),
    'Berg': page('Berg', '''Ein <b>Berg</b> ist eine Form der Landschaft, die sich über die Umgebung erhebt. Wie hoch ein Berg sein muss, ist nicht festgelegt.'''),
    'Mount_Everest': page('Mount Everest', '''Der <b>Mount Everest</b> ist mit 8849 Metern der höchste Berg der Erde. Er liegt im Himalaya an der Grenze zwischen Nepal und China.
Edmund Hillary und Tenzing Norgay standen am 29. Mai 1953 als erste Menschen auf dem Gipfel.''', (('Höhe', '8849 m'), ('Gebirge', 'Himalaya'))),
    'K2': page('K2', '''Der <b>K2</b> ist mit 8611 Metern der zweithöchste Berg der Erde. Er liegt im Karakorum.''', (('Höhe', '8611 m'), ('Gebirge', 'Karakorum'))),
    'Mond': page('Mond', '''Der <b>Mond</b> ist der einzige natürliche Satellit der Erde. Er umkreist die Erde in einem mittleren Abstand von 384.400 Kilometern.
Neil Armstrong betrat ihn am 21. Juli 1969 als erster Mensch.''', (('Mittlerer Durchmesser', '3474,8 km'), ('Umlaufdauer', '27,3 Tage'))),
    'Erde': page('Erde', '''Die <b>Erde</b> ist der dritte Planet des Sonnensystems. Ihr Umfang am Äquator beträgt 40.075 Kilometer. Sie wird vom Mond umkreist.'''),
    'Sonnensystem': page('Sonnensystem', '''Das <b>Sonnensystem</b> besteht aus der Sonne und allem, was sie umkreist. Es hat acht Planeten: Merkur, Venus, Erde, Mars, Jupiter, Saturn, Uranus und Neptun.'''),
    'Blauwal': page('Blauwal', '''Der <b>Blauwal</b> (<i>Balaenoptera musculus</i>) ist das schwerste bekannte Tier der Erdgeschichte. Er wird bis zu 33 Meter lang und bis zu 200 Tonnen schwer.
## Nahrung
Blauwale fressen vor allem Krill, bis zu 3,5 Tonnen am Tag.''', (('Gewicht', 'bis 200 t'), ('Länge', 'bis 33 m'))),
    'Albert_Einstein': page('Albert Einstein', '''<b>Albert Einstein</b> (* 14. März 1879 in Ulm; † 18. April 1955 in Princeton) war ein Physiker. Er entwickelte die Relativitätstheorie.
## Leben
Einstein arbeitete zuerst am Patentamt in Bern. Im Jahr 1922 bekam er den Nobelpreis für Physik des Jahres 1921.
Er heiratete 1903 Mileva Marić.''', (('Geboren', '14. März 1879 in Ulm'), ('Gestorben', '18. April 1955 in Princeton'), ('Beruf', 'Physiker'))),
    'Marie_Curie': page('Marie Curie', '''<b>Marie Curie</b> (* 7. November 1867 in Warschau; † 4. Juli 1934 bei Passy) war eine Physikerin und Chemikerin. Sie entdeckte die Elemente Polonium und Radium.'''),
    'Johann_Wolfgang_von_Goethe': page('Johann Wolfgang von Goethe', '''<b>Johann Wolfgang von Goethe</b> (* 28. August 1749 in Frankfurt am Main; † 22. März 1832 in Weimar) war ein deutscher Dichter. Er schrieb das Drama Faust.'''),
    'Faust': page('Faust', '''<b>Faust</b> steht für:''', links=('Faust._Eine_Tragödie.', 'Faust_(Anatomie)')),
    'Faust._Eine_Tragödie.': page('Faust. Eine Tragödie.', '''<b>Faust. Eine Tragödie.</b> ist ein Drama von Johann Wolfgang von Goethe. Es erschien 1808 und gehört zu den bekanntesten Werken der deutschen Literatur.''', (('Autor', 'Johann Wolfgang von Goethe'), ('Erscheinungsjahr', '1808'))),
    'Faust_(Anatomie)': page('Faust (Anatomie)', '''Eine <b>Faust</b> ist die geschlossene Hand. Die Finger liegen dabei in der Handfläche, der Daumen liegt außen.'''),
    'Deutschland': page('Deutschland', '''<b>Deutschland</b> ist ein Bundesstaat in Mitteleuropa. Es hat 16 Bundesländer und rund 84 Millionen Einwohner. Die Hauptstadt ist Berlin.''', (('Hauptstadt', 'Berlin'), ('Fläche', '357.588 km²'), ('Einwohnerzahl', '84,4 Millionen'), ('Währung', 'Euro'))),
    'Österreich': page('Österreich', '''<b>Österreich</b> ist ein Staat in Mitteleuropa mit rund 9 Millionen Einwohnern. Er grenzt an acht Länder, darunter Deutschland und die Schweiz.''', (('Hauptstadt', 'Wien'), ('Fläche', '83.882 km²'), ('Einwohnerzahl', '9,1 Millionen'), ('Währung', 'Euro'))),
    'Schweiz': page('Schweiz', '''Die <b>Schweiz</b> ist ein Bundesstaat in Mitteleuropa. Sie grenzt an Deutschland, Österreich, Liechtenstein, Italien und Frankreich.''', (('Hauptstadt', 'keine, Bundesstadt ist Bern'), ('Fläche', '41.285 km²'), ('Währung', 'Schweizer Franken'))),
    'Berlin': page('Berlin', '''<b>Berlin</b> ist die Hauptstadt und die größte Stadt Deutschlands. Sie hat rund 3,8 Millionen Einwohner.
## Bevölkerung
|Jahr|Einwohner|
|1900|1.888.848|
|1950|3.336.026|
|2022|3.755.251|''', (('Einwohner', '3.755.251 (31. Dezember 2022)'), ('Fläche', '891,1 km²'))),
    'Hamburg': page('Hamburg', '''<b>Hamburg</b> ist mit 1,9 Millionen Einwohnern die zweitgrößte Stadt Deutschlands. Die Stadt liegt an der Elbe.''', (('Einwohner', '1.892.122 (31. Dezember 2022)'), ('Fläche', '755,1 km²'))),
    'Nil': page('Nil', '''Der <b>Nil</b> ist ein Strom in Afrika. Mit rund 6650 Kilometern gilt er als längster Fluss der Erde. Er mündet in Ägypten ins Mittelmeer.'''),
    'Rhein': page('Rhein', '''Der <b>Rhein</b> ist ein 1233 Kilometer langer Fluss. Er entspringt in den Schweizer Alpen und mündet in den Niederlanden in die Nordsee.''', (('Länge', '1233 km'), ('Mündung', 'Nordsee'))),
    'Elbe': page('Elbe', '''Die <b>Elbe</b> ist ein 1094 Kilometer langer Fluss. Sie entspringt im Riesengebirge und mündet bei Cuxhaven in die Nordsee.''', (('Länge', '1094 km'), ('Mündung', 'Nordsee'))),
    'Photosynthese': page('Photosynthese', '''Die <b>Photosynthese</b> ist ein Vorgang, bei dem Pflanzen mit Licht aus Kohlendioxid und Wasser Zucker herstellen. Dabei entsteht Sauerstoff.'''),
    'Rayleigh-Streuung': page('Rayleigh-Streuung', '''Die <b>Rayleigh-Streuung</b> ist die Streuung von Licht an Teilchen, die viel kleiner sind als seine Wellenlänge. Blaues Licht wird stärker gestreut als rotes. Deshalb erscheint der Himmel am Tag blau.'''),
    'Westliche_Honigbiene': page('Westliche Honigbiene', '''Die <b>Westliche Honigbiene</b> lebt in Völkern mit bis zu 60.000 Tieren. Eine Arbeiterin lebt im Sommer etwa sechs Wochen.'''),
    'Satz_des_Pythagoras': page('Satz des Pythagoras', '''Der <b>Satz des Pythagoras</b> sagt: In jedem rechtwinkligen Dreieck gilt <span class="mwe-math-element"><span class="mwe-math-mathml-inline" style="display: none;"><math alttext="{a^2+b^2=c^2}"><mi>a</mi></math></span><img src="x.svg" class="mwe-math-fallback-image-inline" alt="{\\displaystyle a^{2}+b^{2}=c^{2}}"></span>. Dabei ist c die längste Seite.'''),
    'Gleis_(Beispiel)': page('Gleis (Beispiel)', '''Ein <b>Gleis</b> besteht aus zwei Schienen. <span style="display:none">Never read this.</span>Der Abstand der Schienen heißt Spurweite und beträgt meist 1435 Millimeter.'''),
}
EN = {
    'Eiffel_Tower': page('Eiffel Tower', '''The <b>Eiffel Tower</b> is an iron tower in Paris. It is 330 metres (1,083 ft) tall and was built from 1887 to 1889. It is named after Gustave Eiffel.
## History
It was the tallest structure in the world until 1930.''', (('Height', '330 m (1,083 ft)'), ('Construction started', '28 January 1887'), ('Opening', '31 March 1889'), ('Architect', 'Stephen Sauvestre')), False),
    'Vatican_City': page('Vatican City', '''<b>Vatican City</b> is the smallest country in the world. It lies inside Rome and has about 800 inhabitants.''', (('Area', '0.49 km2'), ('Population', '764')), False),
    'Monaco': page('Monaco', '''<b>Monaco</b> is a small country on the Mediterranean Sea. It is the second smallest country in the world.''', (), False),
    'Country': page('Country', '''A <b>country</b> is an area of land with its own government. There are about 195 countries in the world.''', (), False),
    'Paris': page('Paris', '''<b>Paris</b> is the capital of France. It has about 2.1 million inhabitants.''', (), False),
    'George_Washington': page('George Washington', '''<b>George Washington</b> was the first president of the United States. He was in office from 1789 to 1797.''', (('Born', 'February 22, 1732'), ('Died', 'December 14, 1799')), False),
    'President_of_the_United_States': page('President of the United States', '''The <b>president of the United States</b> is the head of state and the head of government of the United States. The president is elected for four years.''', (), False),
    'Light_bulb': page('Light bulb', '''A <b>light bulb</b> gives light when electricity flows through it. Joseph Swan and Thomas Edison invented useful light bulbs around 1879.''', (), False),
    'Bee': page('Bee', '''<b>Bees</b> are flying insects. They collect nectar and pollen. A honey bee has five eyes and four wings.''', (), False),
    'Zebra': page('Zebra', '''A <b>zebra</b> is an African animal with black and white stripes. It can run at 65 km/h.''', (), False),
}
TURNS_DE = {'Eiffel-Turm': 'Eiffelturm', 'BRD': 'Deutschland', 'Bundesrepublik_Deutschland': 'Deutschland', 'Goethe': 'Johann_Wolfgang_von_Goethe', 'Einstein': 'Albert_Einstein', 'Honigbiene': 'Westliche_Honigbiene', 'Mt._Everest': 'Mount_Everest', 'Pythagoras-Satz': 'Satz_des_Pythagoras'}
TURNS_EN = {'USA': 'President_of_the_United_States', 'Bees': 'Bee', 'Washington,_George': 'George_Washington'}


def make(path, pages, turns, language, code, packing):
    with Creator(path).config_indexing(True, language).config_compression(packing) as c:
        c.set_mainpath('index')
        for name, value in {'Title': 'Wikipedia', 'Language': language, 'Date': '2025-08-15', 'Name': 'wikipedia_%s_all' % code, 'Flavour': 'nopic', 'Creator': 'Test', 'Publisher': 'Test', 'Description': 'Test', 'Tags': 'wikipedia'}.items():
            c.add_metadata(name, value)
        c.add_item(Page('index', 'Hauptseite' if code == 'de' else 'Main Page', '<html><body><h1>Start</h1><p>Test.</p></body></html>'))
        c.add_item(Page('style.css', '', '.x{color:red}', 'text/css', False))
        for name, content in pages.items():
            c.add_item(Page(name, name.replace('_', ' '), content))
        for name, to in turns.items():
            c.add_redirection(name, name.replace('_', ' '), to, {Hint.FRONT_ARTICLE: True})


if __name__ == '__main__':
    with tempfile.TemporaryDirectory() as folder:
        folder = pathlib.Path(folder)
        make(folder / 'wikipedia_de_all_nopic_2025-08.zim', DE, TURNS_DE, 'deu', 'de', Compression.none)
        make(folder / 'wikipedia_en_all_nopic_2025-08.zim', EN, TURNS_EN, 'eng', 'en', Compression.zstd)
        target = pathlib.Path(__file__).with_name('books78.zip')
        with zipfile.ZipFile(target, 'w', zipfile.ZIP_DEFLATED, compresslevel=9) as z:
            for f in sorted(folder.glob('*.zim')):
                z.write(f, f.name)
                print(f.name, f.stat().st_size)
        print(target.name, target.stat().st_size)
