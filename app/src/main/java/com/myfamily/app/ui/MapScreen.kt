package com.myfamily.app.ui

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.myfamily.app.AppViewModel
import com.myfamily.app.Screen
import com.myfamily.app.data.Member
import com.myfamily.app.data.visibleTo
import com.myfamily.app.openMapPoint
import com.myfamily.app.timeAgo
import com.myfamily.app.toast
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker

@Composable
fun MapScreen(vm: AppViewModel, me: Member, focus: String?) {
    val allMembers by vm.members.collectAsState()
    val events by vm.events.collectAsState()
    val members = remember(allMembers, events) { allMembers.visibleTo(me, events) }
    val ctx = LocalContext.current
    val now = rememberNow()
    var selected by remember(focus) { mutableStateOf(focus) }

    val mapView = remember {
        MapView(ctx).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            minZoomLevel = 3.0
            controller.setZoom(15.0)
            controller.setCenter(GeoPoint(30.0444, 31.2357)) // القاهرة لحد ما نعرف المواقع
        }
    }

    val lifecycle = (ctx as ComponentActivity).lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) mapView.onResume()
            if (e == Lifecycle.Event.ON_PAUSE) mapView.onPause()
        }
        lifecycle.addObserver(obs)
        mapView.onResume()
        onDispose {
            lifecycle.removeObserver(obs)
            mapView.onPause()
        }
    }

    val sel = members.firstOrNull { it.id == selected }

    Box(Modifier.fillMaxSize()) {
        AndroidView(
            factory = { mapView },
            modifier = Modifier.fillMaxSize(),
            update = { v -> syncMarkers(v, ctx, members, selected, now) { selected = it } },
        )

        LazyRow(
            Modifier.align(Alignment.TopCenter).fillMaxWidth(),
            contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item { SelChip("👨‍👩‍👧‍👦 الكل", selected == null) { selected = null } }
            items(members, key = { it.id }) { m ->
                SelChip(
                    if (m.hasLoc) "${m.emoji} ${m.name}" else "${m.emoji} ${m.name} ❔",
                    selected == m.id,
                ) {
                    if (m.hasLoc) selected = m.id else toast(ctx, "مفيش موقع لـ ${m.name} لحد دلوقتي")
                }
            }
        }

        if (sel != null) {
            Card(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
                shape = RoundedCornerShape(26.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                elevation = CardDefaults.cardElevation(8.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(sel.emoji, sel.composeColor(), 52.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(sel.name, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, color = Ink)
                            Text(
                                "📍 ${timeAgo(sel.locTime, now)}" + (sel.acc?.let { "  ·  ±${it.toInt()} م" } ?: ""),
                                fontSize = 13.sp, color = Soft,
                            )
                            Text(statusText(sel, now), fontSize = 13.sp, color = Soft)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (sel.hasLoc) {
                            PillAction("🧭 افتح في الخرائط", Teal, { openMapPoint(ctx, sel.lat!!, sel.lng!!, sel.name) }, Modifier.weight(1.4f))
                        }
                        if (sel.id != me.id) {
                            PillAction("💬", Violet, { vm.screen.value = Screen.Chat(sel.id) }, Modifier.weight(0.6f))
                            PillAction("📣", Pink, { vm.callMember(sel.id); toast(ctx, "ناديت على ${sel.name} 📣") }, Modifier.weight(0.6f))
                        }
                    }
                }
            }
        }
    }
}

private fun syncMarkers(
    v: MapView, ctx: Context, members: List<Member>, selected: String?, now: Long,
    onSelect: (String) -> Unit,
) {
    v.overlays.clear()
    val pts = ArrayList<GeoPoint>()
    for (m in members) {
        val lat = m.lat ?: continue
        val lng = m.lng ?: continue
        val p = GeoPoint(lat, lng)
        pts.add(p)
        val mk = Marker(v)
        mk.position = p
        mk.setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        mk.icon = BitmapDrawable(ctx.resources, MarkerIcons.get(ctx, m))
        mk.title = m.name
        mk.snippet = "آخر تحديث ${timeAgo(m.locTime, now)}"
        mk.setOnMarkerClickListener { _, _ -> onSelect(m.id); true }
        v.overlays.add(mk)
    }

    val key = (selected ?: "all") + "|" + pts.isNotEmpty()
    if (v.tag != key) {
        v.tag = key
        val target = members.firstOrNull { it.id == selected && it.hasLoc }
        if (target != null) {
            v.controller.setZoom(16.5)
            v.controller.animateTo(GeoPoint(target.lat!!, target.lng!!))
        } else if (pts.size >= 2) {
            val box = BoundingBox.fromGeoPoints(pts)
            if (box.latitudeSpan < 0.0005 && box.longitudeSpan < 0.0005) {
                v.controller.setZoom(16.0)
                v.controller.setCenter(pts[0])
            } else {
                v.zoomToBoundingBox(box, true, 160)
            }
        } else if (pts.size == 1) {
            v.controller.setZoom(16.0)
            v.controller.setCenter(pts[0])
        }
    }
    v.invalidate()
}
