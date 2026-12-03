/* ---------- where each of the 365 strings wants to be, scene by scene. The physics gets it there. ---------- */
const NS=81;
const SIMH=`#version 300 es
precision highp float;precision highp int;precision highp sampler2D;
layout(location=0) out vec4 oP;layout(location=1) out vec4 oV;layout(location=2) out vec4 oC;
uniform sampler2D uP,uV,uC,uD0,uD1,uK;
uniform float L,uTime,uBeat,uAsp,uDt,uSnap,uFloor,uRot,uSel,uSpin,uProg,uSunS,uBlink,uFly,uYaw,uPit,uPx,uPz,uPull,uPress,uScl,uAct,uTw,uLi,uDk,uRd,uYe,uGrv,uKm,uDm,uSea,uTrn;uniform vec2 uOff,uWnd;uniform float uWk[7],uArm[8];uniform vec4 uPar;
uniform vec2 uLook,uPtr,uPvel,uOrg,uSunP;uniform float uRank[60],uVR[33];uniform vec3 uPl[12],uCA[5];uniform vec4 uWB[5];uniform vec2 uWR[5];
const float PI=3.14159265,TAU=6.2831853,R=.4615;
vec4 aI,aD;vec2 aK;float gW,gC,gE,gK,gT,gF,gS;
mat2 rot(float a){float c=cos(a),s=sin(a);return mat2(c,s,-s,c);}
vec3 turn(vec3 p){p.xz=rot(uYaw)*p.xz;p.yz=rot(uPit)*p.yz;return p;}
float lane(float f,int b){float y=0.;for(int j=0;j<7;j++){float g=clamp(f+(float(j)-3.)*.3,0.,11.);int i=int(min(g,10.));y+=mix(uRank[b+i],uRank[b+i+1],smoothstep(0.,1.,g-float(i)));}return .40-(y/7.-1.)*.2;}
vec3 fib(float i,float N){float y=1.-2.*(i+.5)/N;float a=i*2.39996;float q=sqrt(max(1.-y*y,0.));return vec3(cos(a)*q,y,sin(a)*q);}
vec3 lat(float j,float N,float u){float la=(j+.5)/N*PI,ph=u*TAU*1.01;return vec3(sin(la)*cos(ph),cos(la),sin(la)*sin(ph));}
vec2 sq(float a,float n){vec2 e=vec2(cos(a),sin(a));return e*pow(pow(abs(e.x),n)+pow(abs(e.y),n),-1./n);}
`;
const SHP={
mark:`float g=id<182.?0.:1.;float v=(g<.5?id/181.:(id-182.)/182.)*2.-1.;float x=mix(-1.25,1.25,u);float a=u*3.6+t*.5+g*1.3;float ph=u*TAU*.95-t*.5;
 p=vec3(x*max(uAsp,.5),(g<.5?.13:-.25)+sin(ph)*.13+v*(.135+.02*uBeat)*cos(a),v*.20*sin(a)+.05+.08*cos(ph));gW=.0052;gC=floor((v*.5+.5)*4.99);`,
mins:`float z=mix(-13.,2.75,fract(n+uFly));float a=u*TAU*(.70+.24*r)+r*TAU+z*.16+t*.12;float q=(1.02+.10*sin(a*3.+z*.7)+.04*uBeat)*mix(1.,max(uAsp*.75,1.),.6);
 p=vec3(cos(a)*q,sin(a)*q,z);gW=.016+.020*step(.75,r);gC=mod(id,5.);gE=step(.62,r)*1.1;gT=1.;`,
wheel:`float d=abs(fract(n-uSel+.5)-.5);float hi=exp(-d*d*9000.);float a=TAU*(.25-n+uRot);float q=R*(.40+u*(.06+.48*pow(m,.8)+.04*uBeat*m+.13*hi));
 p=vec3(cos(a)*q,sin(a)*q,u*(.05+.20*m)+.16*hi*u);p.z+=p.y*.42-.10;p.y*=.96;p.y-=.06;gW=.0022+.0026*u+.0085*hi*(.4+.6*u);gC=floor(mod(n*12.,5.));gK=170.;`,
cut:`float A=max(uAsp,.2);float fo=sin(n*(A>.8?92.:46.)+sin(t*.5)*.6);float y=mix(1.15,-1.15,u);
 p=vec3(mix(-1.05,1.05,n)*A,y,.22+fo*.075);p.x+=.010*sin(y*2.4+t*1.2+n*9.)*(u+.2);gW=.0042*max(A/R*.75,1.);gC=floor(clamp(fo*.5+.5+.06*sin(t+n*20.),0.,.99)*4.);gK=130.;
 if(aK.x>=0.){if(u>aK.y){gF=1.;}else{p.y=1.22-(1.22-y)*.28;p.x+=.03*sin(u*40.+id);gK=60.;gS=.25;}if(abs(u-aK.y)<.0135)gW=0.;}`,
disc:`float g=floor(id/5.),s=mod(id,5.);float q=R*(.36+.60*g/72.);float a=TAU*((s+u*1.0)/5.)+g*.35-uSpin;p=vec3(cos(a)*q,sin(a)*q,.004*sin(a*5.+g)*uBeat);p.yz=rot(-.86)*p.yz;p.y+=-.03;
 gW=.0033;gC=mod(g,18.)<1.?3.:mod(g,2.)*4.;gK=260.;`,
race:`float fe=uAsp>.8?.42:.47;float h=floor(id/73.);float j=mod(id,73.);float w=min(u,uProg);float f=clamp(w/fe,0.,1.)*11.;int b=int(h)*12;float y=lane(f,b);float sl=lane(f+.12,b)-lane(f-.12,b);
 float tw=j*2.39996+w*16.+t*1.2;float rr=sqrt(j/72.)*(.036+.007*uBeat);p=vec3(mix(-max(uAsp,R)*1.12,max(uAsp,R)*1.10,w),y+cos(tw)*rr,.03*h+clamp(sl*1.9,-.16,.22)+sin(tw)*rr);p.y-=.02;gW=.0046;gC=h;`,
guess:`float f=u*TAU;float h=floor(id/73.);float o=n*TAU+f*2.;float q=(2.+cos(3.*f))/3.;vec3 c=vec3(cos(2.*f)*q,sin(2.*f)*q,sin(3.*f)*.42);vec2 d=normalize(c.xy+1e-4);float b=.165*(1.+.12*uBeat);
 c.xy+=d*cos(o)*b;c.z+=sin(o)*b;c*=R*.80;p=turn(c)+vec3(0,.0,0);gW=.0046;gC=h;`,
flower:`float l=mod(id,3.);float a=n*TAU;float pe=pow(abs(sin(a*2.5+l*1.05)),.55);float q=u*(.5+.5*pe)*(1.-.24*l)*(1.+.07*uBeat);float b=a+u*.75*sin(t*.45+l)+t*.1*(l-1.);
 p=vec3(cos(b)*q*R,sin(b)*q*R,(sin(u*2.7)*.50-.24*u)*(.4+.4*l)+l*.07);p=turn(p);p.y+=.02;gW=.0068*(.35+u);gC=mod(floor((a*2.5+l*1.05)/3.14159)+l*2.,5.);`,
cal:`vec2 c=vec2((aD.x-5.5)*.0755,.36-aD.y*.0335);float f=aD.w;float rad=mix(.0065,.0145,f);float a=u*TAU*mix(2.,4.5,f)+t*(.4+r)+id;float ht=mix(.015,.15+.05*uBeat*step(.4,r),f);
 p=vec3(c+vec2(cos(a),sin(a))*rad*(1.-.25*u),-.12+u*ht);p*=.93;p.yz=rot(-.62)*p.yz;p.y+=.02;gW=mix(.0020,.0040,f);gC=f>.5?mod(aD.x,3.):4.;gK=110.;gS=1.;`,
worlds:`int w;float a0,ct;if(id<124.){w=0;a0=0.;ct=124.;}else if(id<212.){w=1;a0=124.;ct=88.;}else if(id<278.){w=2;a0=212.;ct=66.;}else if(id<329.){w=3;a0=278.;ct=51.;}else{w=4;a0=329.;ct=36.;}
 vec4 c=uWB[w];float la=((id-a0)+.5)/ct*PI;float ph=u*TAU*1.01;vec3 s=vec3(sin(la)*cos(ph),cos(la),sin(la)*sin(ph));s*=1.+.005*sin(la*9.+ph*3.);s.xy=rot(float(w)*1.3+.5+uWR[w].x)*s.xy;s.yz=rot(.7+uWR[w].y)*s.yz;
 p=c.xyz+s*c.w*(1.+.03*uBeat);gW=c.w*2.05/ct+.0012;gC=float(w);gK=1100.;`,
vase:`float y=mix(-.64,.36,n);float k=n*32.;int i=int(min(k,31.));float q=R*(.22+.50*aD.z+.012*uBeat*sin(n*40.))*mix(uVR[i],uVR[i+1],k-float(i));q*=smoothstep(-.03,.05,n)*.25+.75;
 float a=u*TAU*1.006+t*1.4+n*3.;q+=.0025*sin(a*9.+n*70.);p=vec3(cos(a)*q,y,sin(a)*q);p.yz=rot(.30)*p.yz;gW=.0047;gC=n<.246?0.:(n<.496?1.:(n<.748?2.:3.));if(mod(id,23.)<1.)gC=4.;gK=230.;`,
hour:`if(id<150.){float la=(id+.5)/150.*PI;float ph=u*TAU*1.01;float q=R*(.22+.34*uSunS);vec3 s=vec3(sin(la)*cos(ph),cos(la),sin(la)*sin(ph));s*=1.+.02*uBeat*sin(ph*7.+la*9.);s.xy=rot(.5)*s.xy;s.xz=rot(t*.4)*s.xz;
 p=vec3(uSunP,-.15)+s*q;gW=q*.0165;gC=la<1.05?0.:(la<1.95?1.:2.);gE=.42;}
 else{float g=(id-150.)/214.;float z=mix(-.55,1.75,g);float x=mix(-1.35,1.35,u)*max(uAsp,.62);float wv=.045*sin(x*5.+t*.9+z*3.)+.030*sin(x*9.-t*1.3+z*7.)+.02*uBeat*sin(x*13.-t*3.);p=vec3(x,-.42+wv-.05*z,z);gW=.0080;gC=mod(id,5.)<3.?3.:4.;}`,
eyes:`if(id>=347.){float g=(id-347.)/17.*2.-1.;p=vec3(g*.062*(1.-u),-.02-.16*u,.22+.12*sqrt(max(1.-g*g,0.))*(1.-u*.6));gW=.0075;gC=abs(g)<.5?1.:0.;}
 else{float e=id<174.?-1.:1.;float j=e<0.?id:id-174.;vec2 c=vec2(e*.222,.085);float li=mod(j,3.);float a=j/173.*TAU;
 if(li<1.5){float q=mix(.064+.020*uBeat,.165,u);vec2 o=vec2(cos(a),sin(a));vec2 d=o*q+uLook*.045*(1.-u*.75);float dome=sqrt(max(1.-dot(d,d)/.030,0.));d.y*=uBlink;p=vec3(c+d,.06+.15*dome*mix(.5,1.,uBlink));gW=.0030+.0038*u;gC=u<.32?1.:(mod(j,4.)<1.?1.:0.);gE=.75*uBlink;}
 else{float up=smoothstep(.15,1.,dot(normalize(vec2(e*.75,.95)),vec2(cos(a),sin(a))));float q=.178+u*(.055+.17*up+.012*uBeat);a+=e*u*.35*up+.05*sin(t*1.5+j)*u;p=vec3(c+vec2(cos(a),sin(a))*q,.06+.12*sin(u*2.4)-.14*u);gW=.0105*(1.-u*.75);gC=3.+mod(floor(j/3.),2.);}}p.y-=.02;gK=140.;`,
align:`bool f=id<183.;float j=f?id/182.:(id-183.)/181.;float a=f?u*2.-1.:j*2.-1.,b=f?j*2.-1.:u*2.-1.;vec2 d=vec2(a-uPx,b-uPz);float hh=exp(-dot(d,d)*6.5);
 float w=hh*(.38+.02*uBeat)+.012*sin(a*7.+t*1.3)*cos(b*6.-t)+.012*uBeat*sin(length(d)*16.-t*6.);p=vec3(a*.31,w,b*.31);p.xz=rot(uYaw)*p.xz;p.yz=rot(.70)*p.yz;p.y-=.14;gW=.0021+.0022*hh;gC=hh>.72?4.:(hh>.42?3.:(hh>.16?2.:(f?0.:1.)));gK=70.;gS=1.;`,
harp:`float A=max(uAsp,.2);float x=mix(-.94,.94,n)*A;float top=-.20+.50*m+.03*sin(n*30.+t);float y=mix(-.80,top,u);float dx=0.;for(int i=0;i<12;i++){float d=n-uPl[i].x;float q=uPl[i].y;dx+=uPl[i].z*exp(-q*2.1)*sin(q*34.)*exp(-d*d*1500.);}
 p=vec3(x,y+.02*uBeat*m*u,.14*sin(n*PI)-.05);p.x+=dx*sin(u*3.1)*.05;p.z+=dx*sin(u*3.1)*.16;gW=.0019*max(A/R,1.)+.002*min(abs(dx),1.);gC=abs(dx)>.12?4.:floor(mod(n*12.,4.));gE=min(abs(dx),1.)*1.2;gK=420.;gS=1.;`,
seal:`float a=n*TAU+t*.06;float q=R*.40;float s=q*(.62+.40*m+.03*uBeat);float f=u*TAU*1.004+a;p=vec3(cos(a)*q*.98+cos(f)*s,sin(a)*q*.98+sin(f)*s,.15*sin(f-a)*(.6+m));p=turn(p)*.98;p.y+=.20;gW=.0027;gC=floor(mod(n*15.,5.));`,
gift:`float H=.27;
 if(id<150.){float g=id/149.;vec2 q=sq(u*TAU*1.004,9.)*H;p=vec3(q.x,mix(-.28,.16,g),q.y);gW=.0027;gC=mod(floor(id/5.),2.);}
 else if(id<180.){float g=(id-150.)/29.;vec2 q=sq(u*TAU*1.004,9.)*(H+.025);p=vec3(q.x,mix(.16,.25,g),q.y);gW=.0030;gC=0.;}
 else if(id<255.){float g=(id-180.)/74.;vec2 q=sq(u*TAU*1.004,9.)*(H+.022)*(1.-g);p=vec3(q.x,.253,q.y);gW=.0034;gC=0.;}
 else if(id<297.){float b=id<276.?0.:1.;float v=((id-255.)-b*21.)/20.*2.-1.;vec2 q=sq(u*TAU*1.004+PI*.5,14.);vec3 s=vec3(v*.036,-.015+q.y*.277,q.x*(H+.034));p=b<.5?s:s.zyx;gW=.0030;gC=abs(v)>.75?4.:2.;}
 else{float w=id-297.;if(w<56.){float l=floor(w/14.);float v=mod(w,14.)/13.*2.-1.;float f=u*TAU;float an=l*PI*.5+.78;float ou=.5-.5*cos(f);float rr=ou*.20*(1.+.08*uBeat);float hh=.265+sin(f)*.075+ou*.085+.02*uBeat;vec3 s=vec3(rr,hh,v*.034*(.35+.65*ou));s.xz=rot(an)*s.xz;p=s;gC=abs(v)>.75?4.:2.;}
  else{float v=(w-56.)/11.*2.-1.;float f=u*TAU;p=vec3(cos(f)*.035,.275+sin(f)*.035,v*.04);gC=3.;}gW=.0037;p.y+=uPull;p*=1.+uPull*.4;}
 p=turn(p);p.y-=.16;gK=200.;`,
confetti:`float sp=.10+.16*r;float y=1.25-fract(n*7.31+r*3.7+t*sp*.6)*2.5;float x=(fract(n*57.3+r)*2.-1.)*max(uAsp,.4)*1.05+.05*sin(t*(1.+r)+id);float a=u*TAU*(.5+1.4*r)+t*(1.5+2.*r)+id;float q=.024+.03*r;
 p=vec3(x+cos(a)*q,y+sin(a)*q*.7+(u-.5)*.09,-.20+.13*sin(id*1.7)+.05*cos(a));gW=.0075;gC=mod(id,5.);gK=26.;if(abs(y)>1.18)gT=2.;`
};
const SIMT=`
void main(){ivec2 q=ivec2(gl_FragCoord.xy);float id=float(q.y),u=float(q.x)/80.;aI=texelFetch(uD0,ivec2(q.y,0),0);aD=texelFetch(uD1,ivec2(q.y,0),0);aK=texelFetch(uK,ivec2(q.y,0),0).xy;
 vec4 P=texelFetch(uP,q,0),V=texelFetch(uV,q,0),C=texelFetch(uC,q,0);gW=.004;gC=0.;gE=0.;gK=100.;gT=0.;gF=0.;gS=0.;vec3 g=shape(u);g=(g+vec3(0,.05,0))*uScl-vec3(0,.05,0);gW*=uScl;
 if(uSnap>.5){oP=vec4(g,gW);oV=vec4(0);oC=vec4(uCA[int(gC+.5)],gE);return;}
 vec3 p=P.xyz,v=V.xyz;float r=aI.z,dl=(r*.30+aI.x*.30)*(uTrn>1.5&&uTrn<2.5?.45:1.);float go=smoothstep(dl,dl+.45,L);vec3 a=vec3(0);
 float f=1.-go;a+=f*vec3(sin(p.y*4.+uTime*2.+r*6.),cos(p.x*5.-uTime*1.7+r*9.)-.4,1.1*sin(p.x*3.+p.y*4.+id))*3.2;if(uTrn<.5){if(L<.12){vec3 o=p-vec3(uOrg,-.1);a+=normalize(o+1e-3)*(26.*exp(-dot(o,o)*2.))*(.4+r);}}
 else if(uTrn<1.5){vec3 o=p-vec3(0,-.05,0);a+=f*(vec3(-o.y,o.x,.6*sin(id))*11.-o*7.);}
 else if(uTrn<2.5){if(L<.10)a+=vec3((mod(id,2.)*2.-1.)*62.,0,0)*(.5+r);a-=f*vec3(0,v.y*9.,v.z*6.);}
 else a+=f*vec3(1.4*sin(p.y*5.+id),4.2*(.4+r),1.2*cos(p.x*4.+id));
 a+=uSea*step(gK,200.)*.8*vec3(sin(p.y*3.+uTime*.9+p.z*2.),.3*sin(p.x*3.+uTime*.7),cos(p.x*2.+uTime*.8));float K=gK*uKm*go;a+=(g-p)*K;float D=mix(1.4,2.*sqrt(gK*uKm)*.66*uDm,go*smoothstep(0.,.6,L));
 /* the hand: a soft finger along the line of sight */
 vec3 cam=vec3(0,0,3),dir=normalize(vec3(uPtr,0)-cam);vec3 w=p-cam;vec3 pe=w-dir*dot(w,dir);float nr=exp(-dot(pe,pe)*130.)*uPress;if(gS<.5||gS>.5){a+=(normalize(pe+1e-4)*24.+vec3(uPvel*9.,-18.))*nr*(gS>.9?.8:gS>.2?1.7:1.);}
 if(gF>.5){a=vec3(sin(p.y*7.+id)*.5,uGrv*(1.+.3*r),.8*sin(id*3.)+.9);D=.5+r*.6;a+=vec3(uPvel*8.,0.)*nr;}
 v=(v+a*uDt)*exp(-D*uDt);float sp=length(v);if(sp>14.)v*=14./sp;p+=v*uDt;
 if(uFloor>.5||gF>.5){float fy=-.80+P.w+.012*mod(id,9.)*step(.5,gF);if(p.y<fy&&p.z>-.6){p.y=fy;v.y=abs(v.y)*.22;v.xz*=.86;if(gF>.5)v.x+=.02*sin(id*9.+u*20.);}}
 if(gT>1.5||(gT>.5&&L>.9)){p=gT>1.5?g:mix(p,g,clamp((L-.9)*1.2,0.,1.));if(gT>1.5||g.z<-12.2||length(p-g)>4.)p=g;if(L>1.8)p=g;v*=.5;}
 if(!(dot(p,p)<900.)){p=g;v=vec3(0);}
 float e=1.-exp(-uDt*(gF>.5?0.:7.)*(.1+go));float wn=gW<.0001?0.:mix(P.w,gW,max(e,step(P.w,.0001)*.5));if(gF>.5&&gW>0.)wn=max(P.w,.003);oP=vec4(p,wn);oV=vec4(v,0.);oC=mix(C,vec4(uCA[int(clamp(gC,0.,4.)+.5)],gE),e);}`;
const simSrc=k=>SIMH+`vec3 shape(float u){float n=aI.x,m=aI.y,r=aI.z,id=aI.w,t=uTime;vec3 p=vec3(0);${SHP[k]}return p;}`+SIMT;
/* ---------- the rest of the box: 31 more objects, all tied from the same 365 strings ---------- */
Object.assign(SHP,{
yarn:`if(id<332.){vec3 ax=normalize(vec3(sin(id*12.9),sin(id*78.2+1.),sin(id*37.7+2.))),e=normalize(cross(ax,vec3(.3,.8,.52))),f=cross(ax,e);float a=u*TAU+r*TAU;float q=.305*(.93+.09*r)*(1.+.015*uBeat);float of=(r-.5)*.5;p=(e*cos(a)+f*sin(a))*q*sqrt(1.-of*of)+ax*q*of;p=turn(p);gW=.0098;gC=mod(floor(id/9.),4.);}
 else{float j=(id-332.)/32.;float v=u*1.9;p=vec3(.12+v*(.5+.3*uAsp),-.30-.10*sin(min(v,1.)*1.57)+.045*sin(v*9.+t*.8)*v,.20+.10*cos(v*7.+t*.6)*v);float b=j*TAU+v*16.;p+=vec3(0,cos(b),sin(b))*.017*sqrt(fract(j*7.3)+.1);gW=.0070;gC=0.;}p.y-=.10;`,
helix:`float A=mix(-1.25,1.25,u);if(id<270.){float s=id<135.?0.:PI;float j=mod(id,135.)/135.*TAU;float a=A*4.2+t*.9+s+uYaw;vec3 c=vec3(cos(a)*.24,A,sin(a)*.24);vec3 o=vec3(cos(a),0,sin(a));p=c+o*cos(j)*.050+vec3(0,1,0)*sin(j)*.050;gW=.0034;gC=s<1.?0.:1.;}
 else{float k=(id-270.)/94.;float b=floor(k*18.99);float y=(b+.5)/19.*2.4-1.2;float a=y*4.2+t*.9+uYaw;float j=id*2.39996;p=vec3(cos(a)*.22*(u*2.-1.),y,sin(a)*.22*(u*2.-1.))+vec3(0,cos(j),sin(j))*.012;gW=.0075;gC=u<.5?2.:3.;}
 p.xy=rot(.62)*p.xy;p.y-=.12;gK=120.;`,
kelp:`float X=(fract(n*89.0+r*.3)*2.-1.)*max(uAsp,.4)*1.15;float h=.75+.85*r+.35*abs(X)/max(uAsp,.4);float z=-.40+.95*fract(n*31.7);float y=-1.1+h*u*.82;p=vec3(X+.10*u*u*sin(t*.8+X*3.+z*4.)+.030*sin(u*13.-t*1.6+id)*u,y,z+.06*u*sin(t*.9+id));
 gW=.0035+.0125*sin(u*PI)*(.55+.45*sin(u*46.+id));gC=mod(id,4.)<1.?mod(floor(id/4.),5.):(r>.5?1.:4.);gK=26.;gS=1.;`,
hglass:`float f=uProg;vec3 q3=vec3(0);if(id<150.){float v=id/149.*2.-1.;float av=abs(v);float q=.026+.235*smoothstep(0.,.62,av)-.05*smoothstep(.8,1.,av);float a=u*TAU*1.004;p=vec3(cos(a)*q,v*.44,sin(a)*q);gW=.0016;gC=4.;}
 else if(id<210.){float s=id<180.?-1.:1.;float j=mod(id-150.,30.)/29.;float a=u*TAU*1.004;float q=j<.5?.275:.275*(1.-(j-.5)*2.);p=vec3(cos(a)*q,s*(.45+.045*min(j*2.,1.)),sin(a)*q);gW=j<.5?.0034:.0105;gC=0.;}
 else if(id<354.){float j=(id-210.)/143.;float a=u*TAU*9.+id;float y,q;if(j<f){float k=j/max(f,.01);float top=.40*pow(f,.55);y=-.43+top*k;q=(.215-.19*pow(k,1.6))*(u*.98+.02);}else{float k=(j-f)/max(1.-f,.01);y=.02+.36*(1.-f)*k;float v=y/.44;q=(.020+.215*smoothstep(0.,.62,v))*(u*.98+.02);}p=vec3(cos(a)*q,y+.004*sin(id*9.),sin(a)*q);gW=.0046;gC=1.+mod(id,2.);gE=.12;}
 else{float y=mix(.03,-.42+.36*pow(f,.55),fract(u*.5+t*1.6+r));p=vec3(.006*sin(id*5.+t*9.),mix(.03,-.42+.36*pow(f,.55),u),.006*cos(id*7.));gW=f<.985?.0024:.0;gC=1.;gE=.3;}
 p.xy=rot(uTw)*p.xy;p.yz=rot(.16)*p.yz;p*=.93;p.y-=.165;gK=240.;`,
gyro:`float b=floor(id/73.);float v=mod(id,73.)/72.*2.-1.;float q=.115+.062*b;float a=u*TAU*1.004;p=vec3(cos(a)*q,sin(a)*q,v*.030)*(1.+.02*uBeat);float th=v*v*.010;p.xy*=1.-th/q;float s=uSpin*(1.45-.24*b);p.xz=rot(s+b*1.1)*p.xz;p.yz=rot(s*.62+b*2.1)*p.yz;p=turn(p);p.y-=.13;gW=.0011+.0004*b;gW=.00085*(1.2+.1*b);gW=.0016;gC=mod(b,5.);gK=420.;`,
whirl:`float k=n;float a=u*TAU*(.55+.5*r)+uSpin*(.45+1.5*(1.-k))+n*91.;float q=(.035+.62*pow(k,1.9))*(1.-.04*u)*mix(1.,max(uAsp*.8,1.),k*.8);float y=mix(-.86,.20,pow(k,.48))+.018*sin(a*3.+t*2.)*k;p=vec3(cos(a)*q,y,sin(a)*q*.75);p.yz=rot(.30)*p.yz;p.y-=.02;gW=(.0035+.0060*k)*sin(clamp(u*1.04,0.,1.)*PI)*.9+.0012;gC=k>.80?(mod(id,3.)<2.?4.:1.):mod(id,4.);gE=.10;gK=90.;`,
fire:`if(id<60.){float k=floor(id/20.);float j=mod(id,20.);float a=k*1.05+.35;vec3 d=vec3(cos(a),0.,sin(a)*.8);vec3 o=vec3(0,cos(j/20.*TAU),sin(j/20.*TAU));p=d*mix(-.30,.30,u)+vec3(0,-.60+.045*k,0)+o*.040;gW=.0082;gC=3.+mod(floor(j/3.),2.);}
 else{float j=(id-60.)/304.;float d=sqrt(r);float a=id*2.39996;float h=(.30+.62*(1.-d)*(.6+.4*sin(t*3.1+id)))*(1.+.12*uBeat+.8*exp(-uAct*1.6));float fl=sin(u*5.5-t*5.+a*1.3)*.055*u+sin(u*11.-t*8.+id)*.018*u;float cl=1.-.80*pow(u,1.2);p=vec3(cos(a)*d*.22*cl+fl+uWnd.x*u*u*.5,-.57+u*h,sin(a)*d*.19*cl+.05*cos(u*6.-t*4.+id)*u);gW=.0150*pow(1.-u,.6)*smoothstep(0.,.12,u)+.0008;gC=d<.62?0.:(fract(id*.37)<.8?1.:2.);gE=.20+.10*(1.-d);gK=75.;gS=.3;}`,
speaker:`float bo=uBeat*.055+.17*exp(-uAct*5.)*cos(uAct*38.);if(id<170.){float k=id/169.;float a=u*TAU*1.004;float q=.012+.268*k;float z=k<.30?.055*sqrt(max(1.-k*k/.09,0.))-.085:(k<.84?mix(-.085,.020,(k-.30)/.54):.020+.034*sin((k-.84)/.16*PI));z+=bo*(1.-smoothstep(.84,1.,k));p=vec3(cos(a)*q,sin(a)*q-.20,.05+z);gW=.0017;gC=k<.30?uRd:(k<.84?uLi:(uLi>1.5?0.:2.));if(k>.965)gC=uLi;}
 else if(id<230.){float k=(id-170.)/59.;float a=u*TAU*1.004;float q=.006+.104*k;float z=k<.5?.045*sqrt(max(1.-k*k*4.,0.)):.018*sin((k-.5)*2.*PI);p=vec3(cos(a)*q,sin(a)*q+.235,.045+z+bo*.25*(1.-k));gW=.0018;gC=k<.5?uRd:uLi;}
 else if(id<330.){float x=((id-230.)/99.*2.-1.)*.335;float e=max(abs(x)-.30,0.)/.035;float h=.535-.035*(1.-sqrt(max(1.-e*e,0.)));p=vec3(x,mix(-h,h*.80,u)-.02,.0);gW=.0037;gC=uDk;}
 else{float j=(id-330.)/34.;vec2 q=sq(u*TAU*1.004,10.)*vec2(.340,.484);p=vec3(q.x,q.y-.074,-.005-.30*j);gW=.0050;gC=uDk;}
 p.xz=rot(uYaw)*p.xz;p.yz=rot(uPit*.5)*p.yz;p*=.93;p.y-=.085;gK=520.;`,
clam:`float op=.16+uPull*1.35;if(id<300.){float to=id<150.?1.:0.;float j=mod(id,150.)/149.;float fi=(j-.5)*2.75;float sc=.5+.5*cos(j*TAU*9.);float l=.40*(1.-.05*(1.-sc))*(1.-.12*abs(j-.5)*2.);float s=u;float x=sin(fi)*l*s,zz=cos(fi)*l*s;float h=(.155+.018*sc)*sin(pow(s,.75)*PI*.93)*(1.-.35*abs(j-.5));vec3 q=vec3(x*1.06,h,zz);float an=to>.5?op:0.;if(to<.5)q.y=-q.y*.85;q.yz=rot(-an)*q.yz;p=q+vec3(0,0,-.16);gW=.0013+.0058*s;gC=to>.5?(sc>.5?0.:2.):(sc>.5?2.:0.);if(s>.93)gC=1.;}
 else{vec3 s=lat(id-300.,65.,u);p=s*.085+vec3(0,.035,.10);gW=.0042;gC=uLi;gE=.15+.5*uPull;}
 p.yz=rot(.42)*p.yz;p.xz=rot(uYaw*.4)*p.xz;p.y-=.30;p*=1.06;gK=160.;`,
tree:`vec3 d=fib(id,365.);float lf=.80+.22*r;vec3 en=d*vec3(.345,.275,.30)*lf+vec3(0,.05+.01*uBeat,0);float a=id*2.39996;float q1=smoothstep(0.,.22,u),q2=smoothstep(.34,.92,u);vec3 ro=vec3(cos(a)*(.16+.14*r),-.755,sin(a)*(.12+.10*r));float tr=.050*(1.-.25*u)*sqrt(fract(n*61.3)*.6+.4);float ta=a+u*5.;vec3 tk=vec3(cos(ta)*tr+.025*sin(u*6.),mix(-.74,.0,smoothstep(0.,.60,u)),sin(ta)*tr);p=mix(mix(ro,tk,q1),en,q2*q2*(3.-2.*q2)*.6+q2*.4);
 p.x+=.02*sin(t*.9+p.y*2.)*max(p.y+.4,0.)+.06*exp(-uAct*2.)*sin(uAct*22.)*max(p.y+.5,0.);float L_=smoothstep(.87,.90,u);float k=(u-.885)/.115;if(L_>.0){p+=vec3(cos(a+k*5.),sin(a*1.7+k*5.),cos(a*2.+k*3.))*.030*k;}p.xz=rot(uYaw)*p.xz;gW=mix(.0046*(1.-.62*u),aD.w>.5?.0125*sin(clamp(k,0.,1.)*PI)+.0015:.0012,L_);gC=L_>.5?(aD.w>.5?mod(aD.x,3.):4.):3.;
 if(abs(u-.875)<.020&&uAct<4.2&&aD.w>.5&&r>.25)gW=0.;if(L_>.5&&uAct<3.6&&uAct>r*.5&&aD.w>.5&&r>.25){gF=1.;}gK=90.;gS=.3;`,
anem:`float y=1.-1.12*(id+.5)/365.;float a=id*2.39996;vec3 d=vec3(cos(a)*sqrt(max(1.-y*y,0.)),y,sin(a)*sqrt(max(1.-y*y,0.)));vec3 ba=vec3(d.x*.15,-.40+d.y*.07,d.z*.15);vec2 sc=(ba+d*.22).xy;vec2 dp=sc-uPtr;float sh=exp(-dot(dp,dp)*22.)*uPress;float len=(.19+.34*m+.06*r)*(1.-.72*sh);float v=max(u-.22,0.)/.78;vec3 up=normalize(d+vec3(0,.35,0));
 vec3 sw=vec3(sin(t*1.1+a+v*3.),.2*sin(t+id),cos(t*.9+a*1.3+v*3.))*.085*v*v*(1.-sh);vec3 gr=vec3(d.x*.21,-.80,d.z*.17);p=u<.22?mix(gr,ba,u/.22):ba+up*len*v+sw;p.xz=rot(uYaw)*p.xz;gW=u<.22?.0105:.0078*(1.-.45*v)+.0085*smoothstep(.90,.96,v)*(aD.w*.7+.3);gC=u<.22?3.:(v>.90?(aD.w>.5?2.:4.):(v>.5?0.:1.));gE=aD.w*smoothstep(.88,.95,v)*.7;gK=48.;gS=1.;`,
bird:`float cr=exp(-uAct*1.5)*smoothstep(0.,.12,uAct);float bob=.012*uBeat;vec3 hc=vec3(uLook.x*.025,.185+bob+cr*.05,.10);float tl=cr*.75;if(id<118.){vec3 s=lat(id,118.,u);p=s*vec3(.215,.235,.215)+vec3(0,-.20,0);p.z-=.02;gW=.0046;gC=mod(floor(id/7.),3.)<2.?uLi:uRd;}
 else if(id<163.){vec3 s=lat(id-118.,45.,u);p=s*vec3(.108,.115,.108);gW=.0060;gC=uLi;p.yz=rot(tl)*p.yz;p+=hc;}
 else if(id<211.){float j=(id-163.)/48.*TAU;float q=mix(.085,.215,pow(u,.8));p=vec3(cos(j)*q,mix(hc.y-.03,-.13-.05*sin(j*6.),u),sin(j)*q*.95+mix(hc.z,-.01,u)+.015*sin(u*PI));gW=.0150*(1.-.55*u);gC=mod(id,2.)<1.?uYe:uRd;}
 else if(id<289.){float j=(id-211.)/77.*2.-1.;float lay=mod(id,3.);float l=.46+.07*lay;float an=j*1.15;float cv=u*1.9;vec2 o=vec2(sin(an),cos(an)*.95);p=vec3(o.x*l*u*(1.-.15*u),-.13+o.y*l*sin(cv*.80)*1.02,-.14-.07*lay-.16*sin(u*2.)+.02*sin(t*2.+j*5.)*u);gW=.0150*sin(clamp(u*.9+.1,0.,1.)*PI*.93)+.003;gC=lay<1.?1.:(lay<2.?0.:3.);}
 else if(id<313.){float k=id-289.;float b=floor(k/6.);float j=mod(k,6.)/5.-.5;float a=u*PI;float hh=.055+.030*sin((b+.6)/4.*PI);p=vec3(j*.026,cos(0.)*.095+sin(a)*hh,.055-b*.040+cos(a)*.026);p.yz=rot(tl)*p.yz;p+=hc;gW=.0062;gC=uRd;}
 else if(id<333.){float k=id-313.;float lo=mod(k,2.);float j=(floor(k/2.)/9.*2.-1.);float ow=cr*.30;p=vec3(j*.026*(1.-u),(lo<.5?.004:-.014)+(lo<.5?1.:-1.)*(1.-abs(j))*.012*(1.-u)+(lo<.5?ow*.35:-ow*.45)*u*.22,.095+.085*u);p.yz=rot(tl)*p.yz;p+=hc;gW=.0062*(1.-.6*u);gC=uRd;}
 else if(id<349.){float k=id-333.;float s=k<8.?-1.:1.;vec3 q=lat(mod(k,8.),8.,u)*.0215*vec3(1,cr>.35?.35:uBlink,1);p=q+vec3(s*.070,.030,.085);p.yz=rot(tl)*p.yz;p+=hc;gW=.0050;gC=uDk;}
 else{float k=id-349.;float s=k<8.?-1.:1.;float j=mod(k,8.);float ta=j<5.?0.:1.;float o=j/5.*TAU;if(ta<.5)p=vec3(s*.075+cos(o)*.007,mix(-.40,-.665,u),sin(o)*.007+.01);else{float w=(j-6.)*.6;p=vec3(s*.075+sin(w)*.085*u,-.672,.01+cos(w)*.105*u);}gW=.0075;gC=uYe;}
 p.xz=rot(uYaw*.9-.35)*p.xz;p.y-=.085;gK=230.;`,
disco:`if(id<250.){float la=(id+.5)/250.*PI;float a=u*TAU*1.004;vec3 s=vec3(sin(la)*cos(a),cos(la),sin(la)*sin(a));float rw=floor(id/10.);float cn=max(floor(44.*sin((rw*10.+5.)/250.*PI)),4.);float cl=floor(u*cn);float h=fract(sin(rw*12.98+cl*78.2)*43758.5);p=s*.300*(1.-.012*step(8.5,mod(id,10.)));p.xz=rot(uSpin+uYaw)*p.xz;float gl=pow(.5+.5*sin(h*40.+t*2.2+cl),9.);gW=mod(id,10.)>8.5?.0015:.0021;gC=h<.60?1.:(h<.74?0.:(h<.88?3.:2.));gE=gl*1.3;}
 else if(id<262.){float o=id;p=vec3(cos(o)*.006,.29+u*1.2,sin(o)*.006);gW=.004;gC=2.;}
 else{float a=id*2.39996+uSpin*1.0;float b=sin(id*7.1)*.9;vec3 d=normalize(vec3(cos(a),b*.8,sin(a)*.45-.25));float fl=step(.45,fract(sin(id*3.7+floor(t*1.87))*91.));p=d*mix(.32,2.4,u);gW=(.0008+.0034*u)*(.35+.65*fl);gC=mod(id,3.)<1.?0.:(mod(id,3.)<2.?3.:4.);gE=1.5*fl+.2;}
 p.y-=.10;gK=420.;`,
jelly:`float pu=sin(t*1.7);float ki=exp(-uAct*1.3);float op=1.+.10*pu-.30*ki*cos(uAct*5.);vec3 o=vec3(uOff.x,uOff.y+.02*pu+.22*ki*sin(min(uAct*2.,1.57)),0.);if(id<200.){float a=n/200.*364.*TAU*1.0;a=id/200.*TAU;float f=u*1.95;float q=.262*sin(min(f,1.75))*mix(1.,op,smoothstep(.3,1.,u));float rf=smoothstep(.82,1.,u);p=vec3(cos(a)*q,.16+.245*cos(f)*(2.-op)+.018*sin(a*12.+t*2.)*rf,sin(a)*q);gW=.0022+.0034*u;gC=mod(floor(id/200.*16.),2.)<1.?0.:2.;if(u>.86)gC=1.;gE=.30+.35*rf;}
 else if(id<320.){float a=(id-200.)/120.*TAU;float l=.42+.46*r;vec3 b=vec3(cos(a)*.245*op,.075,sin(a)*.245*op);p=b+vec3(sin(t*1.2-u*5.+a*2.)*.070*u,-l*u*(1.+.06*pu),cos(t-u*4.+a*3.)*.070*u);p.xz*=1.-.38*u;gW=.0034*(1.-.75*u);gC=mod(id,3.)<1.?3.:(mod(id,3.)<2.?1.:4.);gE=.45+.6*step(.985,fract(u*5.+id*.3-t*.3));gK=34.;}
 else{float a=(id-320.)/45.*TAU;float q=.060+.035*sin(u*26.-t*2.+a*2.);p=vec3(cos(a)*q+.04*sin(t-u*3.)*u,.10-.46*u,sin(a)*q);gW=.0075*(1.-.5*u);gC=1.;gE=.40;gK=44.;}
 p.xz=rot(uYaw*.5)*p.xz;p+=o;p.y-=.05;`,
chain:`float N_=14.;float b=floor(id/365.*N_);float j=(id-b*365./N_)/(365./N_)*TAU;float s=(b+.5)/N_*2.-1.;float W_=mix(1.,min(uAsp*1.35,1.9),step(.8,uAsp));vec2 pl=uOff*(1.-s*s);vec2 c=vec2(s*.50*W_,.34-.86*(1.-pow(abs(s),1.7)))+pl;vec2 dd=vec2(.50*W_,.86*1.7*pow(abs(s)+.001,.7)*sign(s))-2.*s*uOff;vec2 tg=normalize(dd);float L2=length(dd)*(1./N_)*1.28;float a=u*TAU*1.004;float cx=cos(a),sy=sin(a);vec2 q=vec2(cx*.040+sign(cx)*max(L2-.040,.01),sy*.044);vec2 nn=normalize(vec2(cx*.6,sy)+1e-4);q+=nn*cos(j)*.0150;float z=sin(j)*.0150;vec3 v3=mod(b,2.)<1.?vec3(q,z):vec3(q.x,z,q.y);p=vec3(c+tg*v3.x+vec2(-tg.y,tg.x)*v3.y,v3.z+.08);gW=.0036;gC=mod(b,4.);gK=200.;`,
city:`float i7=id+uPar.x;float d=mod(i7,7.),w=floor(i7/7.);float sh=uWk[int(d)];float X=(d-3.)*.117*mix(1.,1.45,step(.8,uAsp));float pr=1.-.55*uPress*exp(-pow((uPtr.x-X)*9.,2.))*step(uPtr.y,.4);float H=(.10+.88*pow(sh,1.35))*pr*(1.+.05*uBeat*sin(d*2.+3.));float k=w/52.;float a=u*TAU*1.004;float qq=.042*(1.-.10*step(.86,k)-.12*step(.95,k));vec2 q=sq(a,12.)*qq*mix(1.,1.3,step(.8,uAsp));if(k>.972)q*=.5;p=vec3(X+q.x,-.70+H*k,q.y);gW=H/52.*.56+.0006;gC=d>4.5?(mod(w,4.)<3.?0.:3.):(mod(w,4.)<3.?mod(d,2.)+1.:4.);gE=d==uPar.y?.25*uBeat:0.;p.xz=rot(uYaw*.5+.30)*p.xz;p.yz=rot(.20)*p.yz;gK=260.;`,
balloon:`vec3 o=vec3(uOff.x,uOff.y+.015*sin(t*.8),.02);float ti=clamp(-uOff.x*.25+.04*sin(t*.6),-.4,.4);if(id<300.){float a=id/300.*TAU+uYaw*.5+t*.12;float q=.325*pow(sin(PI*pow(u,.80)*.915+.0),.72);p=vec3(cos(a)*q,.40-.70*u,sin(a)*q);float g=floor(id/300.*12.);q=u;gW=.0012+.0034*sin(u*PI);gC=mod(g+floor(u*5.)*step(2.,floor(u*5.))*step(floor(u*5.),3.),4.);}
 else if(id<328.){float a=(id-300.)/28.*TAU;p=vec3(cos(a)*mix(.115,.052,u),mix(-.28,-.435,u),sin(a)*mix(.115,.052,u));gW=.0016;gC=4.;}
 else{float j=(id-328.)/36.;vec2 q=sq(u*TAU*1.004,6.)*(.050+.006*step(.9,j));p=vec3(q.x,-.53+.10*j,q.y);gW=.0034;gC=mod(floor(j*9.),2.)<1.?3.:4.;}
 p.xy=rot(ti)*p.xy;p+=o;p.y-=.04;gK=70.;`,
tower:`float N_=uPar.x;float bl=floor(id/365.*N_);float v=fract(id/365.*N_);float hb=.98/N_;float wob=sin(bl*2.3)*.020;float y=-.79+hb*(bl+min(v/.80,1.)*.96);float h=(y+.79);float qB=.205*(1.-.38*bl/N_)*(1.+.05*sin(bl*7.));float a,q;if(v<.80){a=u*TAU*1.004;q=qB*(1.-.06*pow(abs(v/.8*2.-1.),6.));}else{float s=(v-.80)/.20;a=u*TAU*3.+s*TAU;q=qB*(1.-.97*u);}p=vec3(cos(a)*q+wob+uOff.x*h*h*1.1+.012*sin(t*1.3)*h*h,y,sin(a)*q);gW=max(hb*N_/365.*.66,v<.8?.0026:.0052*qB/.2);gC=mod(bl,5.);p.yz=rot(.16)*p.yz;if(uAct>.0+bl*.015&&uAct<3.4){gF=1.;}gK=150.;`,
butter:`float sp=2.2+5.*min(length(uWnd),1.);float f=.45+.62*sin(uSpin*sp*.0+t*2.6);if(id<340.){float sd=id<170.?-1.:1.;float j=mod(id,170.)/169.;float th=mix(-1.42,1.22,j);float ph=th>-.18?.385*pow(max(cos((th-.58)*1.18),0.),.55):.300*pow(max(cos((th+.88)*1.35),0.),.60);ph*=1.+.025*sin(th*26.);float rr=u*ph;float x=cos(th)*rr+.012;float y=sin(th)*rr*1.12;p=vec3(sd*x*cos(f),y+.02,x*sin(f)*.95-.02*u);gW=.0012+.0050*u;float ring=abs(length(vec2(cos(th)*rr-.21,sin(th)*rr-.17))-.0);gC=u>.90?uDk:(ring<.050?3.:(u>.62?(th>-.18?0.:1.):(u>.30?2.:1.)));if(u>.90&&mod(id,11.)<3.&&u<.97)gC=uLi;}
 else if(id<361.){vec3 s=lat(id-340.,21.,u);p=s*vec3(.024,.165,.026)+vec3(0,-.01,0);gW=.0090;gC=uDk;}
 else{float s=mod(id,2.)*2.-1.;p=vec3(s*(.012+.085*u+.02*u*u),.145+.15*sin(u*1.7),.03*u);gW=.0034+.0045*step(.95,u);gC=uDk;}
 p.yz=rot(-.35)*p.yz;p.xy=rot(clamp(-uWnd.x*.5,-.6,.6)+.12)*p.xy;p.xz=rot(uYaw*.3)*p.xz;p+=vec3(uOff.x,uOff.y+.03*sin(t*2.6+1.2),.12);p.y-=.10;gK=190.;`,
fish:`float k=n*TAU*5.+t*(.42+.16*r);float q=(.14+.27*r)*mix(1.,max(uAsp*.62,1.),.7);float y0=(fract(n*57.7)-.5)*.72;float bl=.052+.040*fract(r*7.7);float a=k+(u-.5)*bl/q*1.9;float wg=.014*sin(u*5.+t*9.+id)*(1.-u);p=vec3(cos(a)*(q+wg),y0*(.55+.45*sin(k*.5+id))+.04*sin(a*2.+t),sin(a)*(q+wg)*.75);p.yz=rot(.22)*p.yz;p.y-=.14;
 float bd=sin(pow(clamp((u-.10)/.90,0.,1.),.62)*PI);float ta=smoothstep(.20,.0,u);gW=max(.0165*bd,.0100*ta)*(.7+.5*fract(r*7.7))+.0008;gC=mod(id,7.)<1.?2.:(mod(id,7.)<4.?0.:mod(id,5.));if(u>.80&&u<.86)gC=uDk;gK=46.;gS=.5;`,
ghost:`vec3 o=vec3(uOff,.06);float bo=.02*sin(t*1.5);if(id<325.){float a=id/325.*TAU;float v=max(u-.30,0.)/.70;float q=u<.30?.205*sin(u/.30*1.5708):.205+.115*v*(1.+.36*cos(a*9.+sin(t*.8)+v*2.)*v);float y=u<.30?.335-.20*(1.-cos(u/.30*1.5708)):.135-.66*v;y+=.030*cos(a*9.+1.+t)*v*v;p=vec3(cos(a)*q+.06*v*v*sin(t*1.3+v*3.)-uWnd.x*.14*v*v,y,sin(a)*q);gW=.0023+.0040*u;gC=uLi;gK=60.;}
 else if(id<357.){float k=id-325.;float s=k<16.?-1.:1.;float j=(mod(k,16.)+.5)/8.-1.;float ex=.030,ey=.052*uBlink;float y=j*ey;float w=ex*sqrt(max(1.-j*j,0.));vec2 c=vec2(s*.072+(u*2.-1.)*w+uLook.x*.030,.135+y+uLook.y*.022);p=vec3(c,sqrt(max(.212*.212-c.x*c.x,.001))+.010);gW=.0050;gC=uDk;gK=200.;}
 else{float j=(id-356.5)/4.-1.;float y=j*.030-.004;float w=.034*sqrt(max(1.-j*j,0.));vec2 c=vec2((u*2.-1.)*w+uLook.x*.030,.020+y);p=vec3(c,sqrt(max(.250*.250-c.x*c.x,.001))+.016);gW=.0050;gC=uDk;gK=200.;}
 p+=o;p.y+=bo-.10;`,
boom:`float v=u*2.-1.;float j=id/365.*TAU;float av=sqrt(v*v+.010);vec2 c=vec2(v*.345,.20-.42*av);vec2 tg=normalize(vec2(.345,-.42*v/av));float w=.070*(1.-.30*abs(v))*sqrt(max(1.-pow(abs(v),14.),.0));vec2 o2=vec2(-tg.y,tg.x);float k=fract(id/365.*3.);p=vec3(c+o2*cos(j)*w,sin(j)*w*.36);gW=.0026+.0012*(1.-abs(v));gC=abs(v)>.82?1.:(abs(abs(v)-.60)<.07?2.:(abs(v)<.10?3.:(abs(abs(v)-.30)<.04?2.:0.)));
 float T=uAct/2.6;float fl=T<1.?sin(T*PI):0.;p.xy=rot(T<1.?uAct*11.*(1.-T*T*.0):.22*sin(t*.8)+uYaw)*p.xy;p.yz=rot(.45-.5*fl)*p.yz;p.xz=rot(.25*sin(t*.5))*p.xz;p+=vec3(sin(T*TAU)*.62*step(T,1.)*(.5+.5*max(uAsp,.6)),.18*fl,-3.6*fl);p.y-=.08;gK=T<1.?900.:120.;`,
shell:`float TT=TAU*2.75;float a=n*TT;float gr=exp(-.165*(TT-a));float q=.335*gr;float tb=q*.455*(.80+.34*m);float f=u*TAU*1.004;vec3 c=vec3(cos(a)*q,sin(a)*q,0.);vec3 ra=vec3(cos(a),sin(a),0.);p=c+ra*cos(f)*tb+vec3(0,0,1)*sin(f)*tb*1.05;p.x+=.06;p=turn(p);p.y-=.12;gW=q*TT/365.*.60+.0006;gC=mod(aD.x,2.)<1.?mod(floor(aD.x/2.),3.)*1.:4.;if(m>.999){gC=1.;gE=.6;}gK=170.;`,
octo:`float bo=.012*sin(t*1.4);if(id<54.){vec3 s=lat(id,54.,u);p=s*vec3(.165,.205,.165)*(1.+.02*uBeat);p.y+=.16+bo;p.y-=.02*s.x*s.x;gW=.0078;gC=0.;}
 else if(id<78.){float k=id-54.;float s=k<12.?-1.:1.;float j=(mod(k,12.)+.5)/6.-1.;float w=.044*sqrt(max(1.-j*j,0.))+.002;p=vec3(s*.072+(u*2.-1.)*w,.125+bo+j*.050*max(uBlink,.15),.168-.02*(u*2.-1.)*(u*2.-1.));gW=.0085;gC=uLi;}
 else if(id<94.){float k=id-78.;float s=k<8.?-1.:1.;float j=(mod(k,8.)+.5)/4.-1.;float w=.021*sqrt(max(1.-j*j,0.))+.001;p=vec3(s*.072+(u*2.-1.)*w+uLook.x*.016,.125+bo+(j*.024+uLook.y*.016)*max(uBlink,.1),.181);gW=.0060;gC=uDk;}
 else{float k=min(floor((id-94.)/33.875),7.);float j=mod(id-94.,33.875)/33.875*TAU;float a=-PI*.5+(k-3.5)*.50;float len=uArm[int(k)];vec2 d=vec2(cos(a),sin(a));vec2 pe=vec2(-d.y,d.x);float cu=(k-3.5)*.12;float s=u;vec2 c=vec2((k-3.5)*.034,.03+bo)+d*len*s+pe*(cu*s*s*.9+.050*sin(s*5.-t*1.5+k*1.9)*s);c+=(uPtr-c)*.0;vec3 cc=vec3(c,.06+.09*sin(s*2.6+k)*s*(mod(k,2.)<1.?1.:-1.));float w=.040*(1.-.80*s)+.004;p=cc+vec3(pe*cos(j),sin(j)).xyz*w;gW=.0056*(1.-.60*s)+.0008;gC=k<5.?mod(k,5.):4.;float suc=step(.80,cos(j-1.57))*step(.45,fract(s*13.));if(suc>.5)gC=uLi;gK=100.;gS=.3;}
 p.xz=rot(uYaw*.35)*p.xz;p.y+=.02;`,
cracker:`float x=(n*2.-1.);float ax=abs(x);float q=ax<.46?.105+.004*sin(u*TAU*10.):(ax<.60?mix(.105,.026,smoothstep(.46,.60,ax)):mix(.026,.115,smoothstep(.60,1.,ax))*(1.+.16*cos(u*TAU*9.)*smoothstep(.62,1.,ax)));float a=u*TAU*1.004;float sp=sign(x)*uPull*1.25;float jag=.018*sin(a*7.)*smoothstep(.06,.0,ax)*step(.01,uPull);p=vec3(x*.375+sp+jag*sign(x),cos(a)*q,sin(a)*q);gW=.0017+.0006*q*4.;gC=ax<.46?(mod(floor(x*9.+20.),2.)<1.?0.:3.):(ax<.60?2.:1.);if(abs(ax-.44)<.02)gC=2.;p.xy=rot(.24+.03*sin(t*9.)*uPull*6.)*p.xy;p.xz=rot(clamp(uYaw,-.6,.6)*.6)*p.xz;p.y-=.10;gK=230.;`,
egg:`float v=n*2.-1.;float la=acos(clamp(v,-1.,1.));la=(1.-n)*PI;float y=cos(la);float q=sin(la)*.265*(1.-.17*y);float a=u*TAU*1.004;float zz=.030*(abs(fract(a/TAU*9.)*2.-1.)*2.-1.);float to=step(.56,n);float gp=smoothstep(.07,.0,abs(n-.56));p=vec3(cos(a)*q,y*.335+zz*gp,sin(a)*q);p.y+=to*(uPull*1.1);p.xy=rot(to*uPull*.9)*p.xy;p.xy=rot(.05*sin(t*11.)*exp(-mod(t,2.4)*2.2))*p.xy;p.xz=rot(uYaw)*p.xz;float bd=floor(n*11.);gW=.0034;gC=mod(bd,2.)<1.?4.:mod(floor(bd/2.),4.);if(mod(bd,4.)>1.5&&mod(bd,4.)<2.5&&sin(a*14.)>.2)gC=2.;p.yz=rot(.12)*p.yz;p.y-=.19;gK=240.;`,
bottle:`float a=u*TAU*1.004;if(id<235.){float k=id/234.;float q=k<.06?.165*sqrt(k/.06):(k<.60?.165:(k<.78?mix(.165,.048,smoothstep(.60,.78,k)):.048));if(k>.955)q=.060;p=vec3(cos(a)*q,-.44+.86*k,sin(a)*q);gW=k>.955||k<.05?.0040:.0014;gC=k>.955?4.:(mod(id,2.)<1.?4.:1.);}
 else if(id<320.){float j=(id-235.)/84.;float q=.060*(1.-.25*step(.5,0.));p=vec3(cos(a)*q,-.34+.48*j,sin(a)*q);p.xy=rot(.12)*p.xy;gW=.0046;gC=abs(j-.5)<.07?2.:uLi;gE=.12;}
 else{float j=(id-320.)/44.;float q=j<.5?.047:.047*(1.-(j-.5)*2.);p=vec3(cos(a)*q,.375+.115*min(j*2.,1.),sin(a)*q);p.y+=uPull*1.3;gW=j<.5?.0042:.0052;gC=0.;}
 p.xz=rot(uYaw)*p.xz;p.xy=rot(-.30+.06*sin(t*.9))*p.xy;p.y-=.20+.015*sin(t*1.1);p*=vec3(1);gK=210.;`,
bubbles:`float sp=.10+.18*r;float y=-1.25+fract(n*7.31+r*3.7+t*sp*.5)*2.5;float x=(fract(n*57.3+r)*2.-1.)*max(uAsp,.4)*1.05+.04*sin(t*(1.+r)+id);float a=u*TAU*1.01;float q=.010+.055*r*r;p=vec3(x+cos(a)*q,y+sin(a)*q,-.15+.18*sin(id*1.7));gW=.0016+.028*q;gC=mod(id,5.);gK=30.;gS=.3;if(abs(y)>1.18)gT=2.;`,
chord:`float K=uPar.x;if(id<290.){float a=id/290.*TAU;float b=a*K;vec2 A_=vec2(cos(a),sin(a)),B_=vec2(cos(b),sin(b));vec2 q=mix(A_,B_,u)*.340;p=vec3(q,.075*sin(u*PI)*(1.-length(q)*1.6)+(mod(id,2.)-.5)*.018);gW=.0024;gC=mod(floor(id/29.),4.);}
 else{float j=(id-290.)/75.*TAU;float a=u*TAU*1.004;float q=.352+cos(j+a*6.)*.024;p=vec3(cos(a)*q,sin(a)*q,sin(j+a*6.)*.024);gW=.0046;gC=mod(floor((id-290.)/15.),2.)<1.?4.:0.;}
 p=turn(p);p.y+=.13;`,
spike:`vec3 d=fib(id,365.);float l=.110+.270*pow(m,.65)*(1.+.12*uBeat);p=d*mix(.05,l,u);p=turn(p);p.y+=.13;gW=.0155*pow(1.-u,.75)+.0011;gC=u>.86?1.+mod(id,3.):0.;if(m>.999){gC=1.;gW+=.002;}gK=190.;`,
star5:`float a=n*TAU;float c5=pow(abs(cos(a*2.5)),1.7);float ou=.125+.250*c5;float q=u*ou;float b=a+.10*sin(t*.8+c5*2.)*u*u*c5;p=vec3(cos(b)*q,sin(b)*q,(.085*(1.-u*u)+.030*c5*sin(u*PI))*(1.+.05*uBeat)+.05*u*u*c5*sin(t*.7+mod(floor(a*2.5/PI+.5),5.)*1.7));p.xy=rot(.31)*p.xy;p=turn(p);p.y+=.13;gW=.0012+.0052*u*ou/.37+.0012*step(.5,sin(u*60.));float bp=fract(u*9.+mod(id,2.)*.5);gC=u>.94?1.:(bp<.25?uLi:(c5>.55?0.:2.));gK=130.;`
});
