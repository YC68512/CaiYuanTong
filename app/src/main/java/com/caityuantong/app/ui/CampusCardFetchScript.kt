package com.caityuantong.app.ui

/**
 * 在官方「慧新e校」H5 页面上下文里执行的一卡通只读查询。
 * 只读取页面本来就保存在 sessionStorage 里的登录令牌，只发起 GET 查询；
 * 不登录、不提交密码、不调用任何充值/挂失/修改接口；令牌只回传给原生端做 Keystore 加密保存，不写日志。
 */
object CampusCardFetchScript {
    fun build(): String = """
(function(){
  window.__cytState='loading'; window.__cytResult='';
  function agent(){
    return sessionStorage.getItem('agentType') || sessionStorage.getItem('synjonesAgent') || 'h5';
  }
  var token='';
  try{ token=sessionStorage.getItem('access_token')||localStorage.getItem('access_token')||''; }catch(e){}
  if(!token){
    window.__cytResult=JSON.stringify({ok:false,error:'not_logged_in'});
    window.__cytState='done'; return;
  }
  var H={'synjones-auth':'bearer '+token,'synjones-agent':agent(),'Accept':'application/json'};
  async function get(path){
    try{
      var r=await fetch(path,{method:'GET',credentials:'include',headers:H});
      return {status:r.status,text:await r.text()};
    }catch(e){ return {status:0,text:'',error:String(e)}; }
  }
  async function run(){
    var out={ok:true,token:token,agent:agent()};
    try{
      var info=await get('/berserker-app/frontInfo?synAccessSource='+encodeURIComponent(agent()));
      if(info.status===200){
        try{
          var ir=JSON.parse(info.text)||{};
          var cfg=JSON.parse((ir.data||{}).getEcardConfig||'{}')||{};
          out.ecardType=String(cfg.type||'');
        }catch(e){}
      }
    }catch(e){}
    out.card=await get('/berserker-app/ykt/tsm/queryCard');
    out.recent=await get('/berserker-search/search/personal/turnover?size=30&current=1');
    out.recharge=await get('/berserker-search/search/personal/turnover?size=20&current=1&typeId=2');
    try{
      var cardJson=JSON.parse(out.card.text||'{}');
      var cardList=((cardJson.data||{}).card)||[];
      var account=cardList.length ? (cardList[0].account||'') : '';
      if(account){
        out.frozen=await get('/berserker-app/account/getCardFrozenFlag?account='+encodeURIComponent(account));
      }
    }catch(e){}
    window.__cytResult=JSON.stringify(out); window.__cytState='done';
  }
  run().catch(function(e){ window.__cytState='error'; window.__cytResult=String(e); });
})();
    """.trimIndent()
}
