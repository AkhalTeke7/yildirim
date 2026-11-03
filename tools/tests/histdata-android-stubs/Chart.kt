package com.pricealert.dossier.ui.markets
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pricealert.dossier.data.local.Candle
class MarketUi(val symbol:String, val fixed:Int)
@Composable fun PriceChart(candles:List<Candle>,precision:Int,modifier:Modifier=Modifier,symbol:String="",timeframeLabel:String="",intervalMs:Long=0,resetKey:Any?=null,viewportKey:Any?=null,skinId:String="",backgroundColor:Long=0,candleAppearance:Any?=null){}
