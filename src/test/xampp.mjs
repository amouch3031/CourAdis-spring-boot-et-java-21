import assert from 'node:assert/strict'
import {execFileSync,spawn} from 'node:child_process'
import {randomBytes} from 'node:crypto'
import {readFileSync} from 'node:fs'
import {setTimeout as delay} from 'node:timers/promises'
import {once} from 'node:events'

const random=()=>randomBytes(16).toString('hex')
const principal=process.argv.includes('--principal')
let port=8080
function client(){
  let cookie='', csrf=''
  return async (path,data,status=data?302:200)=>{
    const form=data instanceof FormData
    const body=data && (form?data:new URLSearchParams(data))
    if(body) body.set('_csrf',csrf)
    const r=await fetch('http://127.0.0.1:'+port+path,{
      method:body?'POST':'GET',headers:{cookie},body,redirect:'manual'
    })
    for(const value of r.headers.getSetCookie()) if(value.startsWith('COURSADIS_')) cookie=value.split(';')[0]
    const html=await r.text()
    assert.equal(r.status,status,path+' HTTP '+r.status+' '+(r.headers.get('location')||''))
    if(data) return r.headers.get('location')?.replace('http://127.0.0.1:'+port,'')
    csrf=html.match(/name="_csrf"[^>]*value="([^"]+)"/)?.[1]||csrf
    return html
  }
}
async function login(email,password){
  const c=client()
  await c('/connexion')
  assert.equal(await c('/connexion',{email,password}),'/')
  await c('/')
  return c
}
if(principal){
  const admin=await login('admin@coursadis.test',readFileSync(0,'utf8').trim())
  for(const path of ['/admin/utilisateurs','/admin/matieres','/admin/offres','/cours','/profil']) await admin(path)
  await admin('/deconnexion',{})
  await admin('/admin/utilisateurs',null,302)
  console.log('OK administrateur principal, tableaux, catalogue et deconnexion')
  process.exit(0)
}

const db='ca'+random().slice(0,16)
const password=random()
function sql(input,base=true){
  const args=['--no-defaults','-uroot','-h127.0.0.1','-P3306','-BN','--default-character-set=utf8mb4']
  if(base) args.push(db)
  return execFileSync('C:/xampp/mysql/bin/mysql.exe',args,{input,encoding:'utf8',stdio:['pipe','pipe','pipe']}).replaceAll('\r','').trim()
}
const java=process.env.JAVA_HOME+'/bin/java.exe'
sql('CREATE DATABASE '+db+' CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci',false)
let server, user=false
try{
  const ddl=readFileSync('src/main/resources/schema-mariadb.sql','utf8')
  sql(ddl)
  const tables=[], relations=[]
  for(const [,name,fields] of ddl.matchAll(/CREATE TABLE IF NOT EXISTS (\w+) \(([\s\S]+?)\) ENGINE/g)){
    tables.push(name)
    for(const [,column,target,key] of fields.matchAll(/FOREIGN KEY \(`?(\w+)`?\) REFERENCES (\w+) *\((\w+)\)/g))
      relations.push([name,column,target,key].join('.'))
  }
  assert.equal(relations.length,28)
  for(const base of ['couradis','couradis_demo',db]){
    const names=type=>sql(`SELECT table_name FROM information_schema.tables WHERE table_schema='${base}' AND table_type='${type}'`).split('\n').sort()
    assert.deepEqual(names('BASE TABLE'),tables.sort())
    assert.deepEqual(names('VIEW'),['libres','ressources','vue_cours'])
    const keys=sql(`SELECT CONCAT_WS('.',table_name,column_name,referenced_table_name,referenced_column_name)
        FROM information_schema.key_column_usage WHERE table_schema='${base}' AND referenced_table_name IS NOT NULL`)
    assert.deepEqual(keys.split('\n').sort(),relations.sort())
    for(const name of [...tables,...names('VIEW')]) sql('SELECT COUNT(*) FROM '+base+'.'+name)
  }
  console.log('OK tables, vues et relations des trois schemas')
  sql("CREATE USER '"+db+"'@'localhost' IDENTIFIED BY '"+password+"'")
  user=true
  sql("GRANT SELECT,INSERT,UPDATE,DELETE ON "+db+".* TO '"+db+"'@'localhost'")
  server=spawn(java,['-jar','target/coursadis.jar','--server.port=0','--spring.profiles.active=demo',
    '--spring.datasource.url=jdbc:mariadb://127.0.0.1:3306/'+db+'?tinyInt1isBit=false',
    '--spring.datasource.username='+db],{env:{...process.env,SPRING_DATASOURCE_PASSWORD:password,COURSADIS_INVITE:password}})
  let logs=''
  server.stdout.on('data',s=>{logs+=s})
  server.stderr.pipe(process.stderr)
  for(let i=0;i<120 && server.exitCode===null;i++){
    await delay(500)
    port=Number(logs.match(/Tomcat started on port (\d+)/)?.[1])
    if(port && sql('SELECT COUNT(*) FROM accounts_user')==='5') break
  }
  assert.ok(port && sql('SELECT COUNT(*) FROM accounts_user')==='5','Echec de demarrage du serveur temporaire')
  await parcours()
}finally{
  if(server?.pid && server.exitCode===null){
    const exit=once(server,'exit')
    server.kill()
    await exit
  }
  if(user) sql("DROP USER '"+db+"'@'localhost'",false)
  sql('DROP DATABASE '+db,false)
}

async function parcours(){
  const admin=await login('admin@coursadis.test',password)
  await admin('/admin/matieres',{nom:'Test',actif:true})
  const subject=sql("SELECT id FROM lessons_subject WHERE name='Test'")
  assert.ok(subject)
  await admin('/admin/matieres',{id:subject,nom:'Revision',actif:false})
  assert.equal(sql("SELECT active FROM lessons_subject WHERE name='Revision'"),'0')
  sql('DELETE FROM lessons_subject WHERE id='+subject)
  assert.equal(sql('SELECT COUNT(*) FROM lessons_subject WHERE id='+subject),'0')
  await admin('/admin/offres',{nom:'Test',quantite:2,prix:180,cible:'new',actif:true})
  const offre=sql("SELECT id FROM billing_offer WHERE name='Test'")
  assert.ok(offre)
  await admin('/admin/offres',{id:offre,nom:'Test',quantite:3,prix:240,cible:'regular',actif:false})
  assert.equal(sql('SELECT quantity FROM billing_offer WHERE active=0 AND id='+offre),'3')
  for(const [query,code] of [
    ["INSERT INTO accounts_student VALUES(99999,'test')",1452],
    ["INSERT INTO lessons_subject(name,active) SELECT name,active FROM lessons_subject LIMIT 1",1062],
    ["UPDATE learning_evaluation SET score=21",4025],
    ["INSERT INTO lessons_course(status,slot_id,student_id,subject_id) SELECT status,slot_id,student_id,subject_id FROM lessons_course LIMIT 1",1062]
  ]) assert.throws(()=>sql(query),err=>err.stderr.includes('ERROR '+code+' '))
  console.log('OK CRUD, offres, refus orphelin, doublon, note invalide et double reservation')
  for(const role of ['student','teacher']){
    const c=client()
    await c('/inscription')
    assert.equal(await c('/inscription',{role,email:role+'@example.test',password,confirmation:password}),'/connexion?cree')
  }
  const s=await login('student@example.test',password)
  const t=await login('teacher@example.test',password)
  await s('/admin/utilisateurs',null,403)
  await t('/credits',null,403)
  const id=sql("SELECT id FROM accounts_user WHERE email='student@example.test'")
  await admin('/admin/utilisateurs/'+id,{actif:false})
  await s('/credits',null,302)
  await admin('/admin/utilisateurs/'+id,{actif:true})
  const e=await login('student@example.test',password)
  console.log('OK inscriptions, roles, suspension et reactivation')
  const jeton=(await e('/credits')).match(/name="jeton"[^>]*value="([^"]+)"/)[1]
  await e('/credits',{jeton,offre:1,quantite:1,prix:100})
  assert.equal(sql('SELECT COUNT(*) FROM billing_payment JOIN billing_purchase p ON p.id=purchase_id WHERE student_id='+id),'1')
  const jour=new Date(Date.now()+86400000*2).toISOString().slice(0,10)
  const lien='https://meet.jit.si/'+random()
  await t('/disponibilites',{debut:jour+'T14:00',fin:jour+'T15:00',lien})
  const plage=sql("SELECT id FROM lessons_availability WHERE link='"+lien+"'")
  assert.ok(plage)
  const profId=sql("SELECT id FROM accounts_user WHERE email='teacher@example.test'")
  const link='/professeurs/'+profId+'?'
  const warning='Tes créneaux sont invisibles aux élèves.'
  assert.ok((await t('/disponibilites')).includes(warning))
  assert.ok(!(await e('/recherche')).includes(link))
  await t('/profil',{email:'teacher@example.test',actuel:password,matieres:1,bio:'Maths'})
  assert.ok(!(await t('/disponibilites')).includes(warning))
  for(const filtre of ['', '?matiere=1', '?jour='+jour])
    assert.ok((await e('/recherche'+filtre)).includes(link))
  assert.ok(!(await e('/recherche?matiere=2')).includes(link))
  const cours=await e('/reservation',{plage,matiere:1})
  assert.match(cours,/^\/cours\/\d+$/)
  assert.ok(!(await e(cours)).includes(lien))
  const suiviEleve='/ressources?eleve='+id
  assert.ok((await t(suiviEleve)).includes('action="'+cours+'"'))
  assert.ok(!(await t('/ressources?eleve=2')).includes('action="'+cours+'"'))
  const autreProf=await login('prof@coursadis.test',password)
  assert.ok(!(await autreProf(suiviEleve)).includes('action="'+cours+'"'))
  assert.ok(!(await e('/ressources')).includes('value="confirmer"'))
  if(process.argv.includes('--chrome')){
    const {createRequire}=await import('node:module')
    const {chromium}=createRequire(import.meta.url)('playwright')
    const browser=await chromium.launch({channel:'chrome'})
    try{
      const p=await browser.newPage({baseURL:'http://127.0.0.1:'+port})
      p.setDefaultTimeout(6500)
      p.on('pageerror',err=>console.error(err.message))
      p.on('response',r=>{if(r.status()>=400)console.error(r.status(),r.url())})
      await p.goto('/connexion?manuel')
      await p.fill('input[name=email]','teacher@example.test')
      await p.fill('input[name=password]',password)
      await p.getByText('Se connecter',{exact:true}).click()
      await p.waitForURL('/')
      await p.goto('/notifications')
      await p.getByText('Répondre aux demandes en attente').click()
      await p.waitForURL('/cours?filtre=pending')
      await p.setViewportSize({width:375,height:800})
      await p.waitForSelector('a.seance[href="'+cours+'"]')
      async function ouvrirSuivi(){
        await p.goto('/eleves')
        await p.locator('a.secondaire[href="'+suiviEleve+'"]').click()
        await p.waitForURL(suiviEleve)
        await p.waitForSelector('form[action="'+cours+'"]')
        assert.equal(await p.locator('.seance').count(),1)
        await p.getByText('Comptes rendus des séances',{exact:true}).waitFor()
      }
      await ouvrirSuivi()
      assert.ok(await p.evaluate(()=>document.body.scrollWidth<=innerWidth))
      await p.click('button[value=annuler]')
      await p.click('dialog [value=non]')
      await p.click('button[value=confirmer]')
      await p.click('dialog [value=oui]')
      await p.waitForURL(cours)
      await p.waitForSelector('.etat.confirmed')
      assert.ok((await e(cours)).includes(lien))
      const endpoint=cours.replace('/cours/','/suivi/')
      await t(endpoint+'/bilan',{exercices:'Trop tôt',progres:'',difficultes:'',commentaire:''},403)
      const bad=new FormData()
      bad.set('type','coursepdf')
      bad.set('titre','Faux document')
      bad.set('fichier',new Blob(['texte']),'faux.pdf')
      await t(endpoint+'/depot',bad,422)
      await autreProf(endpoint+'/depot',bad,403)
      assert.equal(sql('SELECT COUNT(*) FROM learning_coursepdf'),'0')
      const student=await browser.newPage({baseURL:'http://127.0.0.1:'+port})
      async function connecter(page,email){
        await page.goto('/connexion?manuel')
        await page.fill('input[name=email]',email)
        await page.fill('input[name=password]',password)
        await page.getByText('Se connecter',{exact:true}).click()
        await page.waitForURL('/')
      }
      await student.setContent('<h1>Géométrie</h1><p>Exercice sur les triangles.</p>')
      const pdf=await student.pdf()
      await connecter(student,'student@example.test')
      await student.goto('/ressources')
      await student.getByText('Cours PDF',{exact:true}).click()
      await student.waitForURL(/type=coursepdf/)
      await ouvrirSuivi()
      await p.click('a[href$="#cours-pdf"]')
      await p.fill('#cours-pdf input[name=titre]','Séance triangles')
      await p.setInputFiles('#cours-pdf input[type=file]',{name:'triangles.pdf',mimeType:'application/pdf',buffer:pdf})
      await p.click('#cours-pdf button')
      await p.click('dialog [value=oui]')
      await p.waitForSelector('.notice')
      await student.getByText('Séance triangles').waitFor({timeout:22000})
      const fichier=await student.locator('.documents a[href^="/fichiers/"]').getAttribute('href')
      const response=await student.request.get(fichier)
      assert.ok(pdf.equals(await response.body()))
      await autreProf(fichier,null,403)
      await admin(fichier,null,403)
      const tiers=await login('eleve@coursadis.test',password)
      await tiers(fichier,null,403)
      assert.ok((await e('/notifications')).includes('Séance triangles'))
      console.log('OK publication PDF, actualisation automatique, octets et droits')
      await ouvrirSuivi()
      assert.equal(await p.locator('button[value=confirmer]').count(),0)
      await p.click('button[value=annuler]')
      await p.click('dialog [value=oui]')
      await p.waitForSelector('.etat.cancelled')
      await e(fichier,null,403)
      assert.ok(!(await e('/ressources')).includes('Séance triangles'))
      assert.equal(sql('SELECT sum(delta) FROM billing_coursecredit WHERE student_id='+id),'1')
      const seconde=await e('/reservation',{plage,matiere:1})
      assert.match(seconde,/^\/cours\/\d+$/)
      await p.setViewportSize({width:1366,height:768})
      await p.goto('/eleves')
      await p.getByText('Voir le suivi',{exact:true}).click()
      await p.waitForSelector('form[action="'+seconde+'"]')
      await p.getByText('Refuser',{exact:true}).click()
      await p.click('dialog [value=oui]')
      await p.waitForSelector('.etat.cancelled')
      assert.equal(sql('SELECT count(*) FROM billing_coursecredit WHERE course_id='+seconde.split('/')[2]),'0')
      assert.ok(!(await t(suiviEleve)).includes('class="seance"'))
      console.log('OK Chrome Eleves > Voir le suivi, confirmation, annulation, remboursement et refus sans debit')
      await connecter(p,'prof@coursadis.test')
      await connecter(student,'eleve@coursadis.test')
      const seance=sql("SELECT id FROM vue_cours WHERE status='confirmed' AND teacher_id=3 LIMIT 1")
      assert.ok(seance)
      const slot=sql('SELECT slot_id FROM lessons_course WHERE id='+seance)
      sql('UPDATE lessons_availability SET start=UTC_TIMESTAMP()-INTERVAL 1 HOUR, end=UTC_TIMESTAMP()+INTERVAL 5 MINUTE WHERE id='+slot)
      await p.goto('/ressources?eleve=2')
      await p.waitForSelector('a[href="/cours/'+seance+'#cours-pdf"]')
      await student.goto('/cours/'+seance)
      await p.goto('/cours/'+seance)
      assert.equal(await p.locator('#compte-rendu form').count(),0)
      sql('UPDATE lessons_availability SET end=UTC_TIMESTAMP()-INTERVAL 1 MINUTE WHERE id='+slot)
      await p.reload()
      await student.waitForSelector('#compte-rendu',{timeout:22000})
      await p.click('#compte-rendu summary')
      await p.fill('textarea[name=exercices]','Révision des fractions')
      await p.fill('textarea[name=commentaire]','Faire les exercices 1 et 2')
      await p.click('#compte-rendu button')
      await p.click('dialog [value=oui]')
      await p.waitForSelector('.notice')
      await student.getByText('Révision des fractions',{exact:true}).waitFor({timeout:22000})
      assert.ok((await tiers('/ressources')).includes('Lire le compte rendu'))
      assert.equal(await student.locator('#compte-rendu form').count(),0)
      console.log('OK Chrome compte rendu après séance et partage automatique')
    }finally{await browser.close()}
  }else{
    await t(cours,{action:'confirmer'})
    assert.ok((await e(cours)).includes(lien))
    await e(cours,{action:'annuler'})
  }
  await t('/disponibilites/'+plage,{})
  assert.equal(sql('SELECT withdrawn FROM lessons_availability WHERE id='+plage),'1')
  assert.equal(sql('SELECT GROUP_CONCAT(delta ORDER BY id) FROM billing_coursecredit WHERE student_id='+id),'1,-1,1')
  await e('/notifications')
  await e('/notifications',{})
  assert.equal(sql('SELECT MAX(`read`=0) FROM accounts_notification WHERE user_id='+id),'0')
  console.log('OK paiement, planning, reservation, video, annulation, remboursement et notifications')
  const prof=await login('prof@coursadis.test',password)
  const eleve=await login('eleve@coursadis.test',password)
  const suivi='/suivi/1/'
  for(const progres of ['Essai','Modification']) await prof(suivi+'bilan',{exercices:'Calcul',progres,difficultes:'RAS',commentaire:'Bien'})
  assert.equal(sql('SELECT progress FROM learning_coursereport WHERE course_id=1'),'Modification')
  const content='a'.repeat(310000)
  for(const type of ['exercise','practicalsheet','evaluation']){
    const form=new FormData()
    for(const [k,v] of Object.entries({type,titre:'Calcul',description:'Test',note:14})) form.set(k,v)
    form.set('fichier',new Blob([content]),'calcul.txt')
    await prof(suivi+'depot',form)
  }
  assert.equal(sql('SELECT COUNT(*) FROM ressources WHERE course_id=1'),'3')
  const path='/fichiers/'+sql('SELECT document_id FROM learning_exercise WHERE course_id=1')
  assert.ok((await eleve(path))===content)
  await e(path,null,403)
  await eleve('/ressources')
  await e('/mot-de-passe',{actuel:password,password:password+'x',confirmation:password+'x'})
  await login('student@example.test',password+'x')
  console.log('OK bilans, exercices, fiches, notes, documents prives et changement de mot de passe')
}
