package com.caityuantong.app.data.jwxt

/**
 * 教务「一次读取全部」脚本：在同一个已登录的 WebView 会话里依次只读获取
 *  - 成绩：当前学期 + 全部学期，各尝试「学生成绩明细查询 / 学生成绩查询」两个入口，取有数据的那个
 *  - 学业情况：学生学业情况查询页面（官方 GPA 所在）
 *  - 考试安排：考试信息查询
 *  - 空闲教室：指定周次/星期/节次，自动尝试校区与学期代码并分页
 * 结果合并为一个 JSON 写到 window.__cytResult，由 Kotlin 端统一解析；任何一项失败都不影响其它项。
 */
object JwxtAllFetchScript {
    fun build(paramsJson: String): String = """
(function(){
  window.__cytState='loading'; window.__cytResult='';
  var P=$paramsJson;
  var origin='https://xk.huel.edu.cn';
  function abs(u){ return u.indexOf('http')===0 ? u : origin+u; }
  function sleep(ms){ return new Promise(function(r){ setTimeout(r,ms); }); }
  async function postRaw(path, form, refer){
    try{
      var resp=await fetch(abs(path),{method:'POST',credentials:'include',referrer:abs(refer||path),
        headers:{'Content-Type':'application/x-www-form-urlencoded;charset=UTF-8','X-Requested-With':'XMLHttpRequest'},
        body:new URLSearchParams(form).toString()});
      return {status:resp.status, text:await resp.text()};
    }catch(e){ return {status:0, text:'', error:String(e)}; }
  }
  async function getRaw(path){
    try{
      var resp=await fetch(abs(path),{method:'GET',credentials:'include',referrer:abs(path),
        headers:{'X-Requested-With':'XMLHttpRequest'}});
      return {status:resp.status, text:await resp.text()};
    }catch(e){ return {status:0, text:'', error:String(e)}; }
  }
  function queryForm(xnm,xqm){
    return {xnm:xnm,xqm:xqm,_search:'false',nd:String(Date.now()),
      'queryModel.showCount':'100','queryModel.currentPage':'1','queryModel.sortName':'','queryModel.sortOrder':'asc',time:'0'};
  }
  async function grades(xnm,xqm){
    // 入口1：cjcx_cxXsgrcj.html（当前明细）；入口2：cjcx_cxDgXscj.html（成绩查询）。两入口都试，取条数更多的有数据响应
    var paths=['/jwglxt/cjcx/cjcx_cxXsgrcj.html?doType=query&gnmkdm=N305005',
               '/jwglxt/cjcx/cjcx_cxDgXscj.html?doType=query&gnmkdm=N305005'];
    var best=null,bestCount=-1,bestPath='',fallback=null,notes=[];
    for(var i=0;i<paths.length;i++){
      var r=await postRaw(paths[i],queryForm(xnm,xqm),paths[i]);
      var data=null; try{ data=JSON.parse(r.text); }catch(e){ data=null; }
      var arr=(data && Array.isArray(data.items)) ? data.items : null;
      notes.push((i===0?'明细入口':'成绩入口')+':'+r.status+':'+(arr?arr.length:'nonjson'));
      if(r.error) notes.push('err='+r.error.slice(0,50));
      if(arr && !fallback) fallback=r.text;
      if(arr && arr.length>0 && arr.length>bestCount){ best=r.text; bestCount=arr.length; bestPath=(i===0?'明细入口':'成绩入口'); }
      await sleep(80);
    }
    return {text: best!==null ? best : (fallback||''), used:bestPath||'', count:(bestCount>0?bestCount:(fallback?0:-1)), notes:notes.join(',')};
  }
  async function academic(){
    var path='/jwglxt/xsxy/xsxyqk_cxXsxyqkIndex.html?gnmkdm=N105515&layout=default';
    var r=await getRaw(path);
    var alertText='',fonts=[],title='',loginHint=false,creditNodes=[];
    try{
      var doc=new DOMParser().parseFromString(r.text,'text/html');
      var ab=doc.querySelector('#alertBox'); if(ab) alertText=(ab.textContent||'').replace(/\s+/g,' ').trim().slice(0,2500);
      var fs=doc.querySelectorAll("font[size='2px'],font[size='2']");
      for(var i=0;i<fs.length && fonts.length<20;i++){ var t=(fs[i].textContent||'').trim(); if(t) fonts.push(t); }
      title=(doc.title||'').trim();
      loginHint=/用户登录|login_slogin/.test(r.text.slice(0,2000));
      // 学分树在页面脚本里（并非渲染后的 DOM 文本）：直接从响应源匹配每个培养类别节点；只返回类别名与三项学分数字
      var re=/"([^"\n]{1,40})&nbsp;[\s\S]{0,400}?要求学分[\s\S]{0,160}?[:：][\s\S]{0,60}?([0-9]+(?:\.[0-9]+)?|0|&nbsp;)[\s\S]{0,180}?获得学分[\s\S]{0,160}?[:：][\s\S]{0,60}?([0-9]+(?:\.[0-9]+)?|0|&nbsp;)[\s\S]{0,180}?未获得学分[\s\S]{0,160}?[:：][\s\S]{0,60}?([0-9]+(?:\.[0-9]+)?|0|&nbsp;)[\s\S]{0,1200}?<span\s+id=['"]showKc([^'"]*)['"]\s*>/g;
      var rm; while((rm=re.exec(r.text))!==null && creditNodes.length<80){ creditNodes.push({name:rm[1],req:rm[2],earned:rm[3],missed:rm[4],id:rm[5]}); }
    }catch(e){}
    return {status:r.status,alertText:alertText,fonts:fonts,title:title,htmlLen:r.text.length,loginHint:loginHint,creditNodes:creditNodes,error:r.error||''};
  }
  async function exams(){
    var path='/jwglxt/kwgl/kscx_cxXsksxxIndex.html?doType=query&gnmkdm=N358105';
    var r=await postRaw(path,queryForm(P.xnm,P.xqm),path);
    return {status:r.status,text:r.text||'',error:r.error||''};
  }
  async function rooms(){
    var base='/jwglxt/cdjy/cdjy_cxKxcdlb.html?doType=query&gnmkdm=N2155';
    var refer='/jwglxt/cdjy/cdjy_cxKxcdlb.html?gnmkdm=N2155&layout=default';
    function makeForm(xqm,xqh,page){
      return {zd_fzdm:'N211205-kxcdlb',xnm:P.xnm,xqm:xqm,xqh_id:xqh,jyfs:'0',syr:'',syrxm:'',
        cdmc:'',qszws:'',jszws:'',cdlb_id:'',cdejlb_id:'',cd_id:'',lh:'',cdjylx:'',
        sfbhkc:'',sfkpk:'',sfkjy:'',zcd:String(P.zcd),xqj:String(P.xqj),jcd:String(P.jcd),
        sidx:'cdbh',sord:'asc',page:String(page),rows:'20',
        'queryModel.showCount':'20','queryModel.currentPage':String(page)};
    }
    function compactRoom(r){
      return {cd_id:r.cd_id||'',cdmc:r.cdmc||r.jsmc||r.roomName||'',jxlmc:r.jxlmc||r.jasmc||r.jasm||'',
        lh:r.lh||r.lch||'',zws:r.zws||r.czrs||r.zss||r.capacity||'',cdlbmc:r.cdlbmc||r.cdlb||r.type||'',xqmc:r.xqmc||r.campusName||''};
    }
    var attempts=[]; var lastKeys=''; var lastStatus=0;
    for(var xi=0;xi<P.xqhs.length;xi++){
      for(var mi=0;mi<P.xqms.length;mi++){
        var xqh=P.xqhs[xi], xqm=P.xqms[mi];
        var all=[]; var seen={}; var total=-1; var okJson=false; var stop=false;
        var pageLog=[]; var metaInfo=''; var itemKeys='';
        for(var page=1;page<=30 && !stop;page++){
          var r=await postRaw(base,makeForm(xqm,xqh,page),refer);
          lastStatus=r.status;
          if(r.error){ attempts.push(xqm+'/'+xqh+'/network'); stop=true; break; }
          var data=null; try{ data=JSON.parse(r.text); }catch(e){ data=null; }
          if(!data || typeof data!=='object'){ attempts.push(xqm+'/'+xqh+'/'+lastStatus+'/nonjson'); stop=true; break; }
          lastKeys=Object.keys(data).join(',');
          var arr=Array.isArray(data.items)?data.items:(Array.isArray(data.rows)?data.rows:null);
          if(!arr){ attempts.push(xqm+'/'+xqh+'/'+lastStatus+'/noitems'); stop=true; break; }
          okJson=true; pageLog.push(arr.length);
          if(!itemKeys && arr.length>0) itemKeys=Object.keys(arr[0]).join(',');
          if(!metaInfo) metaInfo='pageSize='+data.pageSize+',totalPage='+data.totalPage+',showCount='+data.showCount+',limit='+data.limit+',totalResult='+data.totalResult;
          if(arr.length===0) break;
          var added=0;
          for(var i=0;i<arr.length;i++){
            var raw=arr[i]||{}; var key=JSON.stringify(raw);
            if(!seen[key]){ seen[key]=1; all.push(compactRoom(raw)); added++; }
          }
          var tc=Number(data.totalCount||0); var rc=Number(data.records||0);
          if(tc>0) total=tc; else if(rc>0) total=rc;
          if(added===0) stop=true;
          if(total>0 && all.length>=total) stop=true;
          if(page<30) await sleep(50);
        }
        if(all.length>0){
          return {items:all,totalCount:total>0?total:all.length,attempts:attempts.length+1,usedXqm:xqm,usedXqh:xqh,lastKeys:lastKeys,pagesRead:pageLog.length,pageLog:pageLog.join(','),meta:metaInfo,itemKeys:itemKeys};
        }
        attempts.push(xqm+'/'+xqh+'/'+lastStatus+(okJson?'/empty':'/bad'));
      }
    }
    return {items:[],totalCount:0,attempts:attempts.length,lastKeys:lastKeys,detail:attempts.join(';')};
  }
  async function run(){
    var out={ok:true};
    try{ out.gradesCurrent=await grades(P.xnm,P.xqm); }catch(e){ out.gradesCurrent={text:'',used:'',count:-1,notes:'exception:'+String(e)}; }
    try{ out.gradesAll=await grades('',''); }catch(e){ out.gradesAll={text:'',used:'',count:-1,notes:'exception:'+String(e)}; }
    try{ out.academic=await academic(); }catch(e){ out.academic={status:0,alertText:'',fonts:[],error:String(e)}; }
    try{ out.exams=await exams(); }catch(e){ out.exams={status:0,text:'',error:String(e)}; }
    try{ out.rooms=await rooms(); }catch(e){ out.rooms={items:[],totalCount:0,detail:'exception:'+String(e)}; }
    window.__cytResult=JSON.stringify(out); window.__cytState='done';
  }
  run().catch(function(e){ window.__cytState='error'; window.__cytResult=String(e); });
})();
    """.trimIndent()
}
