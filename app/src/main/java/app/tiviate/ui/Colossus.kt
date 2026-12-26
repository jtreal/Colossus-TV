// Modified for Colossus TV on 2026-12-26. See NOTICE and LICENSE.
package app.tiviate.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import app.tiviate.R

@Composable
fun ColossusMark(modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.colossus_mark), contentDescription = null, modifier = modifier)
}

/** Hand-drawn, resolution-independent coastal panorama for the first-run page. */
@Composable
fun Headland(modifier: Modifier) {
    Canvas(modifier.clipToBounds().background(Brush.verticalGradient(listOf(Color(0xff0a172c),Color(0xff163458),Color(0xff0c203b))))) {
        val w = size.width
        val h = size.height
        val sky = Brush.verticalGradient(listOf(Color(0xff092045),Color(0xff144b98),Color(0xff3480df),Color(0xffffa674)),0f,h*.62f)
        drawRect(sky)
        val water = Brush.verticalGradient(listOf(Color(0xff3874bb),Color(0xff1a4787),Color(0xff0a1c34),Color(0xff081727)),h*.62f,h)
        drawRect(water,Offset(0f,h*.62f))
        // Anchor the horizon to the panel and keep the Colossus at the same aspect ratio in both orientations.
        val unit = minOf(w/600f,h/720f)
        withTransform({ translate(w*.56f,h*.62f);scale(unit,unit,pivot=Offset.Zero) }) {
            fun polygon(col: Color, vararg pts: Int) {
                val p=Path()
                p.moveTo(pts[0].toFloat(),pts[1].toFloat())
                for(i in 2 until pts.size step 2) p.lineTo(pts[i].toFloat(),pts[i+1].toFloat())
                p.close()
                drawPath(p,col)
            }
            val cream=Color(0xffffeed0)
            val ink=Color(0xff0b2042)
            val navy=Color(0xff102e57)
            val light=Color(0xff9fd4ff)
            val sun=Offset(105f,-82f)
            drawCircle(Brush.radialGradient(listOf(Color(0x89ffc09b),Color.Transparent),sun,185f),185f,sun)
            drawCircle(cream,53f,sun)
            polygon(Color(0xff5876ab),-1200,-63,-460,-86,-354,-47,-273,-82,-142,-25,-90,-36,18,-10,74,-27,92,-17,174,-49,235,-46,343,-104,510,-75,1200,-55,1200,0,-1200,0)
            polygon(Color(0xff214e88),-1200,-12,-375,-28,-313,-46,-254,-20,-145,-40,-89,-23,-46,-16,-15,0,-1200,0)
            polygon(Color(0xff275087),52,0,145,-20,175,-14,283,-55,1050,-28,1050,0)
            val rng=kotlin.random.Random(129)
            repeat(74) {
                val y = rng.nextFloat()*168f+2
                val x = (rng.nextFloat()-.5f)*1100f
                drawLine(light.copy(alpha=.12f),Offset(x,y),Offset(x+4f+rng.nextFloat()*72f,y),1.2f)
            }
            repeat(28) {
                val y=2f+it*3.7f
                val x=105f+(rng.nextFloat()-.5f)*(.6f*y+22f)
                val r=rng.nextFloat()*(42f-it)+4f
                drawLine(cream.copy(alpha=.74f-it*.022f),Offset(x-r,y),Offset(x+r,y),1.8f)
            }
            // Distant boat and Colossus.
            polygon(ink,110,24,153,24,144,31,117,31)
            polygon(cream,130,-11,130,21,112,21)
            polygon(Color(0xffceddf2),133,-18,133,21,152,21)
            // The bronze guardian of the harbour, with a torch and a wind-blown cloak.
            val brass = Color(0xffcd9568)
            val face = Color(0xff345579)
            polygon(ink,-156,-80,-151,-105,-68,-105,-63,-80)
            polygon(face,-147,-105,-142,-115,-75,-115,-72,-105)
            polygon(ink,-128,-207,-145,-196,-158,-170,-180,-151,-166,-152,-193,-131,-164,-138,-147,-153,-154,-122,-116,-168)
            polygon(navy,-124,-200,-155,-161,-146,-166,-151,-139,-125,-170)
            polygon(ink,-134,-118,-126,-127,-121,-153,-124,-164,-119,-188,-127,-206,-114,-214,-110,-213,-105,-209,-91,-204,-95,-179,-91,-160,-95,-148,-77,-124,-70,-116,-92,-116,-107,-143,-112,-146,-115,-121,-117,-115,-135,-115)
            polygon(face,-107,-169,-96,-169,-97,-149,-84,-126,-100,-145)
            polygon(brass,-94,-168,-92,-161,-96,-150,-79,-125,-93,-139,-99,-149)
            polygon(navy,-121,-164,-120,-152,-126,-126,-116,-148,-114,-167)
            polygon(face,-115,-207,-106,-198,-94,-202,-99,-189,-96,-178,-110,-181,-102,-187,-106,-196)
            polygon(ink,-119,-207,-115,-219,-118,-229,-113,-235,-102,-236,-98,-228,-95,-223,-99,-222,-100,-216,-106,-216,-104,-209)
            polygon(brass,-103,-232,-98,-227,-95,-223,-99,-222,-101,-217,-105,-218,-103,-225)
            polygon(ink,-117,-227,-126,-235,-114,-231,-116,-244,-108,-234,-103,-246,-103,-234,-92,-240,-98,-229)
            polygon(ink,-120,-210,-133,-205,-144,-185,-129,-170,-124,-176,-133,-186,-120,-194)
            polygon(ink,-98,-203,-91,-206,-81,-225,-72,-242,-71,-257,-65,-258,-62,-247,-66,-233,-74,-210,-86,-196,-95,-188)
            polygon(brass,-86,-211,-70,-244,-76,-222,-86,-202,-94,-199)
            polygon(ink,-71,-252,-81,-266,-55,-266,-66,-252,-66,-240,-72,-240)
            drawCircle(Brush.radialGradient(listOf(Color(0x85ffe69b),Color.Transparent),Offset(-68f,-274f),53f),53f,Offset(-68f,-274f))
            polygon(Color(0xffffb75e),-74,-266,-79,-275,-77,-292,-71,-283,-65,-307,-64,-287,-58,-293,-57,-277,-63,-266)
            polygon(cream,-73,-266,-74,-277,-69,-274,-65,-290,-62,-273,-65,-266)
            polygon(navy,-1200,-38,-380,-87,-321,-54,-262,-77,-212,-58,-162,-87,-101,-82,-80,-94,-39,-61,-8,-54,35,-14,60,4,11,14,-152,18,-1200,84)
            polygon(ink,-1200,-77,-393,-66,-300,-28,-255,-36,-207,-4,-179,-12,-114,39,-77,45,-24,74,-1200,121)
            polygon(Color(0xff0a1d39),-1200,25,-356,38,-295,59,-247,50,-153,98,-105,100,0,146,-1200,220)
            repeat(23) {
                val x= -380f+rng.nextFloat()*209f
                val y= -54f+rng.nextFloat()*76f
                val r=10+rng.nextFloat()*34f
                val p=Path().apply { moveTo(x,y-r); lineTo(x+r*.24f,y+3); lineTo(x-r*.24f,y+3);close() }
                drawPath(p,ink)
            }
            for((x,y) in listOf(30 to -205, 52 to -220, 77 to -210)) {
                val p=Path().apply {moveTo(x-8f,y-3f);quadraticTo(x-1f,y-3f,x.toFloat(),y+1f);quadraticTo(x+2f,y-3f,x+8f,y-4f)}
                drawPath(p,ink,style=Stroke(1.8f))
            }
        }
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xff081526)),h*.68f,h*.97f))
    }
}
