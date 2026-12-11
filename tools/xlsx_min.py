"""Lecteur xlsx minimal (les fichiers INSEE ont une feuille de style que openpyxl refuse)."""
import zipfile, re, xml.etree.ElementTree as ET
NS = {'m': 'http://schemas.openxmlformats.org/spreadsheetml/2006/main'}
def col(ref):
    n = 0
    for ch in re.match(r'[A-Z]+', ref).group(): n = n * 26 + ord(ch) - 64
    return n - 1
def read(path):
    z = zipfile.ZipFile(path)
    ss = []
    if 'xl/sharedStrings.xml' in z.namelist():
        for si in ET.fromstring(z.read('xl/sharedStrings.xml')).findall('m:si', NS):
            ss.append(''.join(t.text or '' for t in si.iter('{%s}t' % NS['m'])))
    wb = ET.fromstring(z.read('xl/workbook.xml'))
    names = [s.get('name') for s in wb.find('m:sheets', NS)]
    sheets = {}
    for i, name in enumerate(names, 1):
        root = ET.fromstring(z.read(f'xl/worksheets/sheet{i}.xml'))
        rows = []
        for r in root.iter('{%s}row' % NS['m']):
            row = {}
            for c in r.findall('m:c', NS):
                v = c.find('m:v', NS); t = c.get('t')
                if t == 'inlineStr':
                    val = ''.join(x.text or '' for x in c.iter('{%s}t' % NS['m']))
                elif v is None: val = None
                elif t == 's': val = ss[int(v.text)]
                else: val = v.text
                row[col(c.get('r'))] = val
            rows.append([row.get(k) for k in range(max(row) + 1)] if row else [])
        sheets[name] = rows
    return sheets
