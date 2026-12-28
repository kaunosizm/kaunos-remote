import * as THREE from 'three';
import './style.css';

const mount = document.querySelector('#game');
const scene = new THREE.Scene();
scene.background = new THREE.Color(0x8ca6bd);
scene.fog = new THREE.Fog(0x8ca6bd, 22, 68);
const camera = new THREE.PerspectiveCamera(76, innerWidth/innerHeight, .1, 100);
camera.position.set(0,1.7,8);
const renderer = new THREE.WebGLRenderer({antialias:false,powerPreference:'high-performance'});
renderer.setPixelRatio(Math.min(devicePixelRatio,1.5));
renderer.setSize(innerWidth,innerHeight);
renderer.shadowMap.enabled=false;
renderer.outputColorSpace=THREE.SRGBColorSpace;
mount.appendChild(renderer.domElement);

scene.add(new THREE.HemisphereLight(0xdcecff,0x39404a,2.0));
const sun=new THREE.DirectionalLight(0xffffff,2.2);sun.position.set(-8,15,7);scene.add(sun);
const mat=(color,roughness=1)=>new THREE.MeshStandardMaterial({color,roughness});
const floor=new THREE.Mesh(new THREE.PlaneGeometry(70,70),mat(0x59636c));floor.rotation.x=-Math.PI/2;floor.position.y=-.08;scene.add(floor);
const grid=new THREE.GridHelper(70,35,0x89939c,0x77818b);grid.position.y=-.06;scene.add(grid);
function box(x,y,z,sx,sy,sz,color){const m=new THREE.Mesh(new THREE.BoxGeometry(sx,sy,sz),mat(color));m.position.set(x,y,z);scene.add(m);return m}
for(let i=-1;i<=1;i++){box(i*13,2,-18,12,4,.8,0x34485a);box(i*13,2,18,12,4,.8,0x34485a)}
box(-20,2,0,.8,4,36,0x34485a);box(20,2,0,.8,4,36,0x34485a);
for(let i=0;i<12;i++){const x=(i%4-1.5)*8,z=-9-Math.floor(i/4)*5;box(x,1.1,z,2.3,2.2,2.3,[0x52616d,0x465b6b,0x655b50][i%3])}
for(let i=0;i<8;i++){const pole=box(-17+i*4.8,3,-16,.12,6,.12,0xffb21a);box(-17+i*4.8,6,-16,.6,.12,.12,0xffb21a)}
const player={x:0,z:8,y:1.7,vy:0,yaw:0,pitch:0,health:100,score:0,time:90};
const bots=[];
function makeBot(x,z){const g=new THREE.Group();const body=new THREE.Mesh(new THREE.CapsuleGeometry(.42,.75,3,6),mat(0xe5a23c));body.position.y=.85;g.add(body);const head=new THREE.Mesh(new THREE.SphereGeometry(.25,8,6),mat(0xd9dfe5));head.position.y=1.55;g.add(head);const ring=new THREE.Mesh(new THREE.TorusGeometry(.48,.055,4,12),mat(0x35d0b0));ring.rotation.x=Math.PI/2;ring.position.y=.15;g.add(ring);g.position.set(x,0,z);scene.add(g);bots.push({group:g,phase:Math.random()*6,alive:true,baseX:x,baseZ:z})}
for(let i=0;i<7;i++)makeBot((i%4-1.5)*7,-8-Math.floor(i/4)*8);
const ray=new THREE.Raycaster();let running=false,paused=false,last=0,elapsed=0,fireCooldown=0;
const $=id=>document.getElementById(id);
function updateHud(){$('score').textContent=String(player.score).padStart(3,'0');$('health').textContent=player.health;$('time').textContent=Math.ceil(player.time)}
function message(t){$('message').textContent=t}
function start(){player.score=0;player.health=100;player.time=90;player.x=0;player.z=8;player.y=1.7;player.vy=0;player.yaw=0;player.pitch=0;camera.position.set(0,1.7,8);camera.rotation.set(0,0,0);bots.forEach((b,i)=>{b.alive=true;b.group.visible=true;b.group.position.set(b.baseX,0,b.baseZ)});running=true;paused=false;elapsed=0;$('overlay').style.display='none';$('pause').textContent='Ⅱ';updateHud();message('HEDEFLERİ BUL VE ETİKETLE')}
function finish(){running=false;$('overlay').style.display='grid';$('overlay-title').textContent='ANTRENMAN TAMAMLANDI';$('overlay-copy').textContent='Toplam skorun: '+player.score+' • Yeniden deneyerek rekorunu geliştirebilirsin.';$('start').textContent='TEKRAR OYNA'}
function togglePause(){if(!running)return;paused=!paused;$('pause').textContent=paused?'▶':'Ⅱ';message(paused?'DURAKLATILDI':'DEVAM EDİYOR')}
$('start').addEventListener('click',start);$('pause').addEventListener('click',togglePause);
function shoot(){if(!running||paused||fireCooldown>0)return;fireCooldown=.22;ray.setFromCamera(new THREE.Vector2(0,0),camera);const targets=bots.filter(b=>b.alive).flatMap(b=>b.group.children);const hits=ray.intersectObjects(targets,false);if(hits.length&&hits[0].distance<34){const bot=bots.find(b=>b.alive&&b.group===hits[0].object.parent);if(bot){bot.alive=false;bot.group.visible=false;player.score+=100;message('+100 • HEDEF ETİKETLENDİ');updateHud();return}}message('HEDEF ISKALANDI')}
$('fire').addEventListener('pointerdown',e=>{e.preventDefault();shoot()});renderer.domElement.addEventListener('click',()=>{if(running&&matchMedia('(pointer:fine)').matches)renderer.domElement.requestPointerLock?.()});
addEventListener('mousedown',e=>{if(e.button===0&&document.pointerLockElement===renderer.domElement)shoot()});
let keys={};addEventListener('keydown',e=>{keys[e.code]=true;if(e.code==='Space'&&running&&player.y<=1.71)player.vy=5.4;if(e.code==='Escape')togglePause()});addEventListener('keyup',e=>keys[e.code]=false);
let stick={x:0,y:0},stickPointer=null;const zone=$('stick-zone'),knob=$('stick');
function stickMove(e){const r=zone.getBoundingClientRect(),cx=r.left+r.width/2,cy=r.top+r.height/2;let dx=e.clientX-cx,dy=e.clientY-cy,len=Math.hypot(dx,dy),max=37;if(len>max){dx=dx/len*max;dy=dy/len*max}stick.x=dx/max;stick.y=dy/max;knob.style.transform='translate('+dx+'px,'+dy+'px)'}
zone.addEventListener('pointerdown',e=>{stickPointer=e.pointerId;zone.setPointerCapture(e.pointerId);stickMove(e)});
zone.addEventListener('pointermove',e=>{if(e.pointerId===stickPointer)stickMove(e)});
function resetStick(){stickPointer=null;stick.x=0;stick.y=0;knob.style.transform='translate(0,0)'}
zone.addEventListener('pointerup',resetStick);zone.addEventListener('pointercancel',resetStick);
let lookPointer=null,lastX=0,lastY=0;
addEventListener('pointerdown',e=>{if(e.pointerType==='touch'&&e.clientX>innerWidth*.38&&e.target!==$('fire')&&e.target!==$('jump')){lookPointer=e.pointerId;lastX=e.clientX;lastY=e.clientY}});
addEventListener('pointermove',e=>{if(e.pointerId===lookPointer&&running&&!paused){const dx=e.clientX-lastX,dy=e.clientY-lastY;player.yaw-=dx*.004;player.pitch=Math.max(-.65,Math.min(.65,player.pitch-dy*.0035));lastX=e.clientX;lastY=e.clientY}});
addEventListener('pointerup',e=>{if(e.pointerId===lookPointer)lookPointer=null});
$('jump').addEventListener('pointerdown',()=>{if(running&&!paused&&player.y<=1.71)player.vy=5.4});
function animate(now){requestAnimationFrame(animate);const dt=Math.min((now-last)/1000,.04)||0;last=now;if(running&&!paused){elapsed+=dt;player.time-=dt;fireCooldown=Math.max(0,fireCooldown-dt);if(player.time<=0||player.health<=0){player.time=Math.max(0,player.time);finish()}const forward=(keys.KeyW||keys.ArrowUp?1:0)-(keys.KeyS||keys.ArrowDown?1:0)-stick.y;const side=(keys.KeyD||keys.ArrowRight?1:0)-(keys.KeyA||keys.ArrowLeft?1:0)+stick.x;const speed=6;player.x+=(Math.cos(player.yaw)*side+Math.sin(player.yaw)*forward)*speed*dt;player.z+=(Math.sin(player.yaw)*side-Math.cos(player.yaw)*forward)*speed*dt;player.x=THREE.MathUtils.clamp(player.x,-18.5,18.5);player.z=THREE.MathUtils.clamp(player.z,-17,17);player.vy-=12*dt;player.y+=player.vy*dt;if(player.y<1.7){player.y=1.7;player.vy=0}camera.position.set(player.x,player.y,player.z);camera.rotation.order='YXZ';camera.rotation.set(player.pitch,player.yaw,0);bots.forEach((b,i)=>{if(!b.alive)return;b.phase+=dt; b.group.position.x=b.baseX+Math.sin(b.phase*.7+i)*.8;b.group.position.z=b.baseZ+Math.cos(b.phase*.6+i)*.45;b.group.rotation.y=Math.sin(b.phase)*.12});updateHud()}renderer.render(scene,camera)}
requestAnimationFrame(animate);
addEventListener('resize',()=>{camera.aspect=innerWidth/innerHeight;camera.updateProjectionMatrix();renderer.setSize(innerWidth,innerHeight);renderer.setPixelRatio(Math.min(devicePixelRatio,1.5))});
