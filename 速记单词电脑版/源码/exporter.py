# -*- coding: utf-8 -*-
"""手写 OOXML 导出错题本 .xlsx（权重 > 0.5），双工作表，不依赖第三方库。"""
import zipfile
import xml.sax.saxutils as saxutils


def _esc(s):
    return saxutils.escape(str(s or ''))


def _cell(ref, value, style=0):
    v = '' if value is None else str(value)
    return (f'<c r="{ref}" s="{style}" t="inlineStr">'
            f'<is><t xml:space="preserve">{_esc(v)}</t></is></c>')


def _sheet(title, rows):
    parts = ['<?xml version="1.0" encoding="UTF-8" standalone="yes"?>',
             '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">',
             '<sheetViews><sheetView workbookViewId="0">'
             '<pane ySplit="2" topLeftCell="A3" activePane="bottomLeft" state="frozen"/>'
             '</sheetView></sheetViews>',
             '<sheetFormatPr defaultRowHeight="16"/>',
             '<cols><col min="1" max="1" width="18" customWidth="1"/>'
             '<col min="2" max="2" width="34" customWidth="1"/>'
             '<col min="3" max="3" width="42" customWidth="1"/>'
             '<col min="4" max="4" width="30" customWidth="1"/>'
             '<col min="5" max="7" width="10" customWidth="1"/></cols><sheetData>']
    parts.append('<row r="1" ht="24" customHeight="1">'
                 + _cell('A1', f'速记单词 · 错题本 · {title}（仅权重 > 0.5）', 1)
                 + '</row>')
    headers = ['单词', '正确翻译', '例句', '错写翻译', '正确次数', '错误次数', '不会次数']
    parts.append('<row r="2" ht="21" customHeight="1">'
                 + ''.join(_cell(chr(65 + i) + '2', h, 2) for i, h in enumerate(headers))
                 + '</row>')
    r = 3
    for row in rows:
        height = min(150, max(22, 15 * max(1, str(row[1]).count('\n') + 1,
                                           str(row[2]).count('\n') + 1,
                                           str(row[3]).count('\n') + 1) + 6))
        cells = [_cell('A' + str(r), row[0], 5),
                 _cell('B' + str(r), row[1], 3),
                 _cell('C' + str(r), row[2], 5),
                 _cell('D' + str(r), row[3], 4)]
        for i, val in enumerate(row[4:7]):
            cells.append(_cell(chr(69 + i) + str(r), str(val)))
        parts.append(f'<row r="{r}" ht="{height}" customHeight="1">' + ''.join(cells) + '</row>')
        r += 1
    parts.append(f'<row r="{r+1}" ht="26" customHeight="1">'
                 + _cell('A' + str(r + 1),
                         '说明：错误次数不含“我不会”；“不会次数”单独统计；错写翻译为空表示当时选择了“我不会”。', 7)
                 + '</row>')
    parts.append('</sheetData><mergeCells count="2"><mergeCell ref="A1:G1"/>'
                 f'<mergeCell ref="A{r+1}:G{r+1}"/></mergeCells></worksheet>')
    return ''.join(parts)


CONTENT_TYPES = '''<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
<Default Extension="xml" ContentType="application/xml"/>
<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>'''

ROOT_RELS = '''<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>'''

WORKBOOK = '''<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"
xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
<sheets><sheet name="单词原型抽查表" sheetId="1" r:id="rId1"/>
<sheet name="变形抽查" sheetId="2" r:id="rId2"/></sheets></workbook>'''

WORKBOOK_RELS = '''<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>'''

STYLES = '''<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
<fonts count="4">
<font><sz val="11"/><name val="Calibri"/></font>
<font><b/><sz val="13"/><color rgb="FF2B2B3A"/><name val="Calibri"/></font>
<font><b/><sz val="11"/><name val="Calibri"/></font>
<font><b/><sz val="11"/><color rgb="FF1F6E43"/><name val="Calibri"/></font>
</fonts>
<fills count="5">
<fill><patternFill patternType="none"/></fill>
<fill><patternFill patternType="gray125"/></fill>
<fill><patternFill patternType="solid"><fgColor rgb="FFEDE9FF"/><bgColor indexed="64"/></patternFill></fill>
<fill><patternFill patternType="solid"><fgColor rgb="FFE8F6EC"/><bgColor indexed="64"/></patternFill></fill>
<fill><patternFill patternType="solid"><fgColor rgb="FFFFF7E5"/><bgColor indexed="64"/></patternFill></fill>
</fills>
<borders count="2"><border><left/><right/><top/><bottom/><diagonal/></border>
<border><left style="thin"><color rgb="FFD8D8E8"/></left><right style="thin"><color rgb="FFD8D8E8"/></right>
<top style="thin"><color rgb="FFD8D8E8"/></top><bottom style="thin"><color rgb="FFD8D8E8"/></bottom><diagonal/></border></borders>
<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
<cellXfs count="8">
<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>
<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>
<xf numFmtId="0" fontId="3" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>
<xf numFmtId="0" fontId="0" fillId="3" borderId="1" xfId="0" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>
<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>
<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0" applyAlignment="1"><alignment vertical="center"/></xf>
</cellXfs>
</styleSheet>'''


def export_wrongbook(path, base_rows, variant_rows):
    with zipfile.ZipFile(path, 'w', zipfile.ZIP_DEFLATED) as z:
        for name, content in [
            ('[Content_Types].xml', CONTENT_TYPES),
            ('_rels/.rels', ROOT_RELS),
            ('xl/workbook.xml', WORKBOOK),
            ('xl/_rels/workbook.xml.rels', WORKBOOK_RELS),
            ('xl/styles.xml', STYLES),
            ('xl/worksheets/sheet1.xml', _sheet('单词原型抽查表', base_rows)),
            ('xl/worksheets/sheet2.xml', _sheet('变形抽查', variant_rows)),
        ]:
            z.writestr(name, content.encode('utf-8'))
