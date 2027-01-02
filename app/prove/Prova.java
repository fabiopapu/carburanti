package com.prezzicarburante.app;
import java.io.*; import java.nio.file.*; import java.util.*;
/** Prova fuori dal telefono: percorre tutte le autostrade italiane con i prezzi del giorno. */
public class Prova {
  static List<Consigli.Stazione> leggi(String f) throws Exception { List<Consigli.Stazione> o=new ArrayList<>(); for(String r:Files.readAllLines(Paths.get(f))){String[] a=r.split("\t",-1);Consigli.Stazione s=new Consigli.Stazione();s.la=Double.parseDouble(a[0]);s.lo=Double.parseDouble(a[1]);s.prezzo=Double.parseDouble(a[2]);s.servito=a[3].equals("1");s.nome=a[4];s.comune=a[5];o.add(s);}return o;}
  static List<Colonnine.Punto> colonnine(String f) throws Exception { List<Colonnine.Punto> o=new ArrayList<>(); for(String r:Files.readAllLines(Paths.get(f))){String[] a=r.split("\t",-1);Colonnine.Punto p=new Colonnine.Punto();p.la=Double.parseDouble(a[0]);p.lo=Double.parseDouble(a[1]);p.kw=Integer.parseInt(a[2]);p.gestore=a[3];for(String z:a[4].split(","))if(!z.isEmpty())p.prese.add(z);o.add(p);}return o;}
  public static void main(String[] x) throws Exception {
    long t0=System.nanoTime(); Autostrade r=new Autostrade(new BufferedReader(new InputStreamReader(new FileInputStream(x[0]),"UTF-8")));
    double km=0; for(Autostrade.Catena c:r.catene) km+=c.prog[c.prog.length-1]/1000; System.out.printf("carico %d ms, %d catene, %.0f km di carreggiate%n",(System.nanoTime()-t0)/1000000,r.catene.size(),km);
    for(String[] carb:new String[][]{{"gasolio","2.160"},{"benzina","1.910"},{"gpl","0.933"}}){
      t0=System.nanoTime(); List<Consigli.Stazione> l=leggi(x[1]+"/"+carb[0]+".tsv"); Consigli k=new Consigli(r,l); System.out.printf("%s: preparo %d ms%n",carb[0],(System.nanoTime()-t0)/1000000);
      double auto=Double.parseDouble(carb[1]); List<Double> v=new ArrayList<>(); int tot=0;
      for(Autostrade.Catena c:r.catene) for(double m=0;m<c.prog[c.prog.length-1];m+=10000){Autostrade.Posto p=new Autostrade.Posto();p.c=c;p.metri=m;Consigli.Consiglio q=k.migliore(p,auto,40,15);tot++;v.add(q==null?0:Math.max(0,q.risparmio));}
      Collections.sort(v); System.out.printf("  risparmio migliore entro 25 km, 40 litri: 10%%=%.1f 25%%=%.1f meta'=%.1f 75%%=%.1f 90%%=%.1f max=%.1f; >=2 euro nel %.0f%% dei punti, >=4 nel %.0f%%%n",v.get(tot/10),v.get(tot/4),v.get(tot/2),v.get(tot*3/4),v.get(tot*9/10),v.get(tot-1),100.0*v.stream().filter(a->a>=2).count()/tot,100.0*v.stream().filter(a->a>=4).count()/tot);
    }
    Colonnine col=new Colonnine(colonnine(x[2]));
    Consigli k=new Consigli(r,leggi(x[1]+"/gasolio.tsv")), kb=new Consigli(r,leggi(x[1]+"/benzina.tsv"));
    Guida.Voce v=(t,d,la,lo,n,ch)->{conta++;System.out.println("   ["+ora/60000+" min] "+t+"\n        "+d+(ch?" Vuoi andarci?":""));};
    for(String[] q:new String[][]{{"sì","1"},{"Si grazie","1"},{"ok va bene","1"},{"no","-1"},{"no va bene così","-1"},{"non adesso","-1"},{"boh","0"},{"sinistra","0"},{"Sì, portami","1"},{"casino","0"}}) if(Risposta.leggi(q[0])!=Integer.parseInt(q[1])) System.out.println("RISPOSTA SBAGLIATA "+q[0]);
    // autostrade
    for(double[] a:new double[][]{{45.7365,7.3700,95},{45.3510,9.3170,130},{43.80,11.13,170},{41.99,12.65,20}}) for(int e=0;e<2;e++){
      Autostrade.Posto p=r.trova(a[0],a[1],a[2],5000); if(p==null){System.out.println("partenza non trovata");continue;}
      Guida.Scelte s=new Guida.Scelte(); s.carburante="il gasolio"; s.prezzoAuto=2.16; if(e==1) s.carburante="";
      System.out.println((e==0?"== gasolio ":"== elettrica ")+p.c.sigla); ora=0; Guida g=new Guida(r,e==0?k:null,e==0?null:col,s,v);
      percorri(r,p,120000,(la,lo,ro)->{ora+=2000;g.posizione(ora,la,lo,33,ro,8);});
    }
    // partenza da ferma in posti diversi
    for(double[] a:new double[][]{{45.7060,7.1650},{45.0703,7.6869},{41.9,12.5},{39.2,9.1},{46.95,11.0}}) for(int e=0;e<2;e++){ Guida.Scelte s=new Guida.Scelte(); s.carburante="la benzina"; s.prezzoAuto=1.91; System.out.println("== parto da "+a[0]+" "+a[1]); ora=0; new Guida(r,e==0?kb:null,e==0?null:col,s,v).posizione(0,a[0],a[1],0,-1,10); }
    // strada normale: Torino -> Pinerolo in linea retta a 60 all'ora
    Guida.Scelte s=new Guida.Scelte(); s.carburante="la benzina"; s.prezzoAuto=1.91; Guida g=new Guida(r,kb,null,s,v); ora=0; System.out.println("== strada normale 35 km");
    double A=45.03,B=7.62,C=44.885,D=7.33,ro=Autostrade.rotta(A,B,C,D); for(int i=0;i<=1000;i++){ora+=2100;g.posizione(ora,A+(C-A)*i/1000,B+(D-B)*i/1000,16,ro,8);}
    // statale accanto all'autostrada, a 90 all'ora ma 150 m di lato: non deve credere di essere in autostrada
    Autostrade.Posto p=r.trova(45.7365,7.3700,95,3000); Guida g2=new Guida(r,k,null,s,v); int[] n={0};
    percorri(r,p,60000,(la,lo,r0)->{double b=Math.toRadians(r0+90);ora+=2000;g2.posizione(ora,la+150*Math.cos(b)/111195,lo+150*Math.sin(b)/111195/Math.cos(Math.toRadians(la)),25,r0,10);if(g2.inAutostrada)n[0]++;}); System.out.println("statale parallela: volte in autostrada "+n[0]);
  }
  static long ora; static int conta;
  interface Passo{void vai(double la,double lo,double rotta);}
  static void percorri(Autostrade r,Autostrade.Posto p,double metri,Passo f){ Autostrade.Catena c=p.c; double m=p.metri,fatti=0; while(fatti<metri){ int n=c.prog.length-1; if(m>=c.prog[n]){ Autostrade.Posto q=null; for(double av=60;av<400&&q==null;av+=60){double b=Math.toRadians(Autostrade.rotta(c.la[n-1],c.lo[n-1],c.la[n],c.lo[n]));Autostrade.Posto z=r.trova(c.la[n]+av*Math.cos(b)/111195,c.lo[n]+av*Math.sin(b)/111195/Math.cos(Math.toRadians(c.la[n])),Math.toDegrees(b),40);if(z!=null&&z.c!=c)q=z;} if(q==null){System.out.println("   fine strada dopo "+Math.round(fatti/1000)+" km");break;} c=q.c;m=q.metri;continue; } int i=1; while(c.prog[i]<m) i++; double t=(m-c.prog[i-1])/(c.prog[i]-c.prog[i-1]); f.vai(c.la[i-1]+t*(c.la[i]-c.la[i-1]),c.lo[i-1]+t*(c.lo[i]-c.lo[i-1]),Autostrade.rotta(c.la[i-1],c.lo[i-1],c.la[i],c.lo[i])); m+=66;fatti+=66; } }
}
