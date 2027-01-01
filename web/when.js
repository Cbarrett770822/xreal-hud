// Finds a date and time in spoken words, on this device. whenIn() takes the words apart; whenAt() settles the exact moment.
const WDAYS=["sunday","monday","tuesday","wednesday","thursday","friday","saturday"],MON=["jan","feb","mar","apr","may","jun","jul","aug","sep","oct","nov","dec"];
const NUMS={a:1,an:1,"half an":.5,one:1,two:2,three:3,four:4,five:5,six:6,seven:7,eight:8,nine:9,ten:10,eleven:11,twelve:12,fifteen:15,twenty:20,thirty:30,forty:40,"forty five":45};
const NW="\\d{1,3}|half an|an?|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|fifteen|twenty|thirty|forty five|forty",HW="\\d{1,2}|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve",MW="(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)(?:uary|ruary|ch|il|e|y|ust|tember|t|ober|ember)?";
const numIn=w=>/^\d/.test(w)?+w:NUMS[w.toLowerCase()];
function whenIn(src,now=new Date()){let s=" "+src.replace(/(\d)\s*([ap])\.?\s?m\b\.?/gi,"$1$2m").replace(/[\u2019]/g,"'")+" ";const w={day:null,h:null,m:0,ap:"",part:"",rel:0,end:null,mins:0};
 const cut=(re,f)=>{const m=s.match(new RegExp(re,"i"));if(!m||f(m)===false)return false;s=s.slice(0,m.index)+" "+s.slice(m.index+m[0].length);return true};
 const plus=n=>{const d=new Date(now);d.setHours(0,0,0,0);d.setDate(d.getDate()+n);return d},time=(h,m,ap)=>{h=numIn(h);m=+(m||0);if(h>23||m>59||(ap&&(h>12||h<1)))return false;w.h=h;w.m=m;w.ap=(ap||"").toLowerCase()};
 const date=(d,mo,y)=>{const t=new Date(y||now.getFullYear(),mo,d);if(t.getMonth()!==mo||t.getDate()!==d)return false;if(!y&&t<plus(0))t.setFullYear(t.getFullYear()+1);w.day=t};
 cut(`\\bin (?:about )?(${NW}) (minute|min|hour|hr|day|week)s?( and a half)?(?: (?:and )?(${NW}) min(?:ute)?s?)?\\b`,m=>{const n=numIn(m[1])+(m[3]?.5:0),u=m[2].toLowerCase();if(u==="day"||u==="week")w.day=plus(Math.round(n*(u==="week"?7:1)));else w.rel=n*(u[0]==="h"?60:1)+(m[4]?numIn(m[4]):0)});
 if(!w.day&&!w.rel)cut("\\b(?:on )?(?:the )?day after tomorrow\\b",()=>{w.day=plus(2)})||cut("\\b(?:tomorrow|tmr)\\b",()=>{w.day=plus(1)})||cut("\\btoday\\b",()=>{w.day=plus(0)})||cut("\\byesterday\\b",()=>{w.day=plus(-1)})||cut("\\btonight\\b",()=>{w.day=plus(0);w.part="night"})||cut("\\bthis (morning|afternoon|evening)\\b",m=>{w.day=plus(0);w.part=m[1].toLowerCase()})
  ||cut(`\\b(?:on )?(?:the )?(\\d{1,2})(?:st|nd|rd|th)?(?: of)? ${MW}(?:,? (20\\d\\d))?\\b`,m=>date(+m[1],MON.indexOf(m[2].toLowerCase()),+m[3]||0))||cut(`\\b(?:on )?${MW} (?:the )?(\\d{1,2})(?:st|nd|rd|th)?(?:,? (20\\d\\d))?\\b(?!\\s*(?:[ap]m|:))`,m=>date(+m[2],MON.indexOf(m[1].toLowerCase()),+m[3]||0))
  ||cut("\\b(?:on )?(\\d{1,2})\\/(\\d{1,2})(?:\\/(\\d{2,4}))?\\b",m=>date(+m[1],m[2]-1,m[3]?(+m[3]<100?2000:0)+ +m[3]:0))
  ||cut("\\b(?:on )?(?:(this|next|coming) )?(sunday|monday|tuesday|wednesday|thursday|friday|saturday)\\b",m=>{const t=(WDAYS.indexOf(m[2].toLowerCase())+6)%7,c=(now.getDay()+6)%7,d=(t-c+7)%7,k=(m[1]||"").toLowerCase();w.day=plus(k==="next"?(t>=c?d+7:d):k==="this"?d:d||7)})
  ||cut("\\b(?:on )?the (\\d{1,2})(?:st|nd|rd|th)\\b",m=>{const t=plus(0);t.setDate(1);if(+m[1]<now.getDate())t.setMonth(t.getMonth()+1);const mo=t.getMonth();t.setDate(+m[1]);if(t.getMonth()!==mo||!+m[1])return false;w.day=t})
  ||cut("\\bnext week\\b",()=>{w.day=plus(7)});
 const T="(\\d{1,2})(?:[:.](\\d{2}))?\\s*([ap]m)?";
 if(!w.rel)cut(`\\bfrom ${T} (?:to|until|till) ${T}\\b`,m=>{if(time(m[1],m[2],m[3]||"")===false)return false;w.end=[+m[4],+(m[5]||0),(m[6]||"").toLowerCase()];if(!m[3]&&m[6]&&+m[1]%12<=+m[4]%12)w.ap=w.end[2]})
  ||cut("\\b(?:at |by |around )?(half|quarter) (past|to) ("+HW+")\\s*([ap]m)?\\b",m=>{let h=numIn(m[3]),q=m[1].toLowerCase()==="half"?30:15;if(m[2].toLowerCase()==="to"){h=h===1?12:h-1;q=60-q}return time(h+"",q,m[4])})
  ||cut("\\b(?:at |by |around )?(?:12 )?(noon|midday|midnight)\\b",m=>{const n=m[1].toLowerCase()==="midnight";w.h=n?23:12;w.m=n?59:0;w.ap="exact"})
  ||cut("\\b(?:at |by |around )?(\\d{1,2})[:.](\\d{2})\\s*([ap]m)?\\b",m=>time(m[1],m[2],m[3]))||cut("\\b(?:at |by |around )?(\\d{1,2})\\s*([ap]m)\\b",m=>time(m[1],0,m[2]))||cut(`\\b(?:at |by |around )?(${HW}) o'? ?clock\\b`,m=>time(m[1],0))
  ||cut(`\\b(?:at|by|around) (${HW})(?: (\\d{2}))?\\b(?! (?:jalan|jln|lorong|persiaran|street|road|people|percent))`,m=>time(m[1],m[2]));
 if(!w.part)cut("\\b(?:in the |at )(morning|afternoon|evening|night)\\b",m=>{w.part=m[1].toLowerCase()})||(w.day&&cut("\\b(morning|afternoon|evening|night)\\b",m=>{w.part=m[1].toLowerCase()}));
 if(!w.day&&!w.rel&&w.h===null&&!w.part)return null;
 if(w.h!==null&&!w.end)cut(`\\bfor (?:about )?(${NW}) (minute|min|hour|hr)s?( and a half)?\\b`,m=>{w.mins=(numIn(m[1])+(m[3]?.5:0))*(m[2][0].toLowerCase()==="h"?60:1)});
 w.rest=s.replace(/\s+/g," ").trim().replace(/^(?:(?:on|at|by|to|about|for|that)\b[ ,]*)+/i,"").replace(/(?:[ ,]+(?:on|at|by|to|for|from|and))+$/i,"").replace(/^[\s,.]+|[\s,.?!]+$/g,"");return w}
// With "base", an earlier moment, only what was said changes: "make it 4" keeps the day.
function whenAt(w,base,now=new Date()){if(w.rel)return{at:Math.round((+now+w.rel*6e4)/6e4)*6e4,allDay:false,end:0};
 const d=w.day?new Date(w.day):base?new Date(base.at):new Date(now);d.setHours(0,0,0,0);const isToday=d.toDateString()===now.toDateString(),on=(h,m)=>{const t=new Date(d);t.setHours(h,m,0,0);return t};
 if(w.h===null&&!w.part){if(base&&!base.allDay){const b=new Date(base.at),t=on(b.getHours(),b.getMinutes());return{at:+t,allDay:false,end:base.end?+t+base.end-base.at:0}}return{at:+on(0,0),allDay:true,end:0}}
 const hour=(h,ap,part)=>ap==="exact"||h>12||h===0?h:ap?h%12+(ap==="pm"?12:0):part==="morning"?h%12:part?h%12+12:h===12?12:h<7?h+12:h;
 if(w.h===null){const t=on({morning:9,afternoon:14,evening:19,night:20}[w.part],0);if(!w.day&&!base&&t<=now)t.setDate(t.getDate()+1);return{at:+t,allDay:false,end:0}}
 let t=on(hour(w.h,w.ap,w.part),w.m);if(!w.ap&&!w.part&&isToday&&t<=now&&w.h<12&&on(w.h+12,w.m)>now)t=on(w.h+12,w.m);
 if(!w.day&&!base&&t<=now){t.setDate(t.getDate()+1);if(!w.ap&&!w.part&&w.h<12)t.setHours(hour(w.h,"",""))}
 let end=w.mins?+t+w.mins*6e4:0;if(w.end){const e=new Date(t);e.setHours(hour(w.end[0],w.end[2],w.part),w.end[1],0,0);while(e<=t)e.setHours(e.getHours()+12);end=+e}
 return{at:+t,allDay:false,end}}
