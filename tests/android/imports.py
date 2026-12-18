"""Transactional JSON and XLSX import and rename. Uses the offline APK harness."""
import io
import json
from zipfile import ZipFile


def workbook(last):
    output = io.BytesIO()
    with ZipFile(output, 'w') as archive:
        archive.writestr('xl/workbook.xml', '<workbook xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Excel" r:id="r1"/></sheets></workbook>')
        archive.writestr('xl/_rels/workbook.xml.rels', '<Relationships><Relationship Id="r1" Type="worksheet" Target="worksheets/sheet1.xml"/></Relationships>')
        rows = ['<row><c r="A1" t="str"><v>Имя</v></c><c r="C1"><v>5</v></c></row>']
        for i in range(2, 503):
            rows.append(f'<row><c r="A{i}" t="str"><v>R{i-1}</v></c><c r="C{i}"><v>{last if i==502 else 1}</v></c></row>')
        archive.writestr('xl/worksheets/sheet1.xml', '<worksheet><sheetData>'+''.join(rows)+'</sheetData></worksheet>')
    return output.getvalue()


def check_imports(p):
    def load(name, data):
        p.click('#tools .more')
        p.locator('#sheet').get_by_role('button',name='Загрузить',exact=True).click()
        p.set_input_files('#importFileInput',dict(name=name, mimeType='application/octet-stream',buffer=data))
        p.click('[data-click=handleImportFile]')

    fail = "()=>{window.original=TabelStorage.commit;TabelStorage.commit=async()=>{throw Error('test quota')}}"
    retry = "()=>{TabelStorage.commit=window.original}"
    p.evaluate(fail)
    data = {'One':{'rows':[{'name':str(i)} for i in range(501)]},'Two':{'rows':[]}}
    load('batch.json',json.dumps(data).encode())
    p.wait_for_selector('#snackbarAction')
    assert p.locator('article').count()==0
    p.evaluate(retry)
    p.click('#snackbarAction')
    p.wait_for_selector('[data-key="One"]')
    assert p.locator('article').count()==2
    assert '2 таблицы' in p.inner_text('#snackbarText')
    assert p.evaluate('async()=>(await TabelStorage.loadAll()).tables.One.rowCount')==501
    print('PASS JSON 501 rows, atomic failure, retry and plural')
    p.evaluate(fail)
    p.click('[data-key="One"] .more')
    p.locator('#sheet').get_by_role('button',name='Переименовать',exact=True).click()
    p.fill('#renameInput','New')
    p.click('#renameConfirmBtn')
    p.wait_for_selector('#renameWriteError')
    assert p.locator('[data-key="New"]').count()==0
    p.evaluate(retry)
    p.click('#renameConfirmBtn')
    p.wait_for_selector('[data-key="New"]')
    p.reload()
    p.wait_for_selector('[data-key="New"]')
    assert p.locator('article').count()==2
    print('PASS rename rollback and retry without duplicates')
    data['Two']['rows']=[{'grades':{'5':10000}}]
    load('bad.json',json.dumps(data).encode())
    p.wait_for_selector('#alertTitle')
    assert 'отменена' in p.inner_text('#alertTitle')
    p.reload()
    p.wait_for_selector('article')
    assert p.locator('article').count()==2
    load('bad.xlsx',workbook(-1))
    p.click('#xlsxConfirmBtn')
    assert '501' in p.inner_text('#xlsxStatus')
    p.click('#xlsxCancelBtn')
    print('PASS invalid JSON batch and Excel count blocked')
    load('good.xlsx',workbook(9999))
    p.evaluate(fail)
    p.click('#xlsxConfirmBtn')
    p.wait_for_selector('#xlsxStatus:has-text("Запись не выполнена")')
    assert p.locator('article').count()==2
    p.evaluate(retry)
    p.click('#xlsxConfirmBtn')
    p.wait_for_selector('[data-key="Таблица"]')
    assert p.evaluate("""async()=>{const t=await TabelStorage.expand((await TabelStorage.loadAll()).tables.Таблица);
        return t.rows.length===501 && t.rows.at(-1).grades[5]==='9999'}""")
    print('PASS Excel 501 rows, write failure, retry and final grade')
