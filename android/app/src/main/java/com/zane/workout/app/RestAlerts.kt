package com.zane.workout.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import com.zane.workout.coredatabase.Diary
import java.util.UUID

internal data class Rest(
    val date:String, val liftId:String, val line:String,
    val seconds:Int, val start:Long=SystemClock.elapsedRealtime()
){
    val due get()=start+seconds*1000L
}

internal fun Diary.restFor(id:String,name:String,seconds:Int):Rest? {
    val lift=today.lifts.find{it.id==id} ?: return null
    val ordinal=lift.sets.filterNot{it.warmup}.indexOfFirst{!it.done}
    val line=if(ordinal<0){
        if(today.free)"$name · 添加下个动作或结束训练" else "$name · 继续下个动作"
    } else buildString {
        append("$name · 准备开始第 ${ordinal+1} 组")
        last(lift.fig).getOrNull(ordinal)?.takeIf{it.done}?.let{append(" · 上次 ${it.performance()}")}
    }
    return Rest(date,id,line,seconds)
}

// Calls run on the main thread. Both alarm paths consume the same one-shot token.
internal object RestAlerts {
    const val OPEN="com.zane.workout.OPEN_REST"
    private const val CHANNEL="rest"
    private const val ID=924
    private const val FLAGS=PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    private fun prefs(c:Context)=c.getSharedPreferences("rest_alert",Context.MODE_PRIVATE)
    private fun alarms(c:Context)=c.getSystemService(AlarmManager::class.java)!!
    private fun manager(c:Context)=c.getSystemService(NotificationManager::class.java)!!
    private var listener:AlarmManager.OnAlarmListener?=null
    var foreground=false

    fun enabled(c:Context)=manager(c).areNotificationsEnabled() &&
        manager(c).getNotificationChannel(CHANNEL)?.importance!=NotificationManager.IMPORTANCE_NONE &&
        (Build.VERSION.SDK_INT<33 || c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)

    fun restore(c:Context):Rest? {
        val p=prefs(c)
        val date=p.getString("date",null) ?: return null
        val rest=Rest(date,p.getString("id","")!!,p.getString("line","")!!,
            p.getInt("seconds",90),p.getLong("start",0L))
        return rest.takeIf{SystemClock.elapsedRealtime() in it.start..(it.due+600000)}
    }

    fun cancel(c:Context){
        prefs(c).edit().clear().apply()
        listener?.let{alarms(c).cancel(it)}
        listener=null
        PendingIntent.getBroadcast(c,ID,Intent(c,RestReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)?.let{alarms(c).cancel(it)}
        manager(c).cancel(ID)
    }

    fun schedule(c:Context,rest:Rest){
        cancel(c)
        val app=c.applicationContext
        val token=UUID.randomUUID().toString()
        prefs(c).edit().putString("token",token).putString("date",rest.date)
            .putString("id",rest.liftId).putString("line",rest.line)
            .putInt("seconds",rest.seconds).putLong("start",rest.start).apply()
        if(!enabled(c))return
        val alarm=alarms(c)
        val pending=PendingIntent.getBroadcast(c,ID,Intent(c,RestReceiver::class.java)
            .putExtra("token",token),FLAGS)
        // The broadcast survives process death. The listener handles short rests while alive.
        alarm.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP,rest.due,pending)
        val callback=AlarmManager.OnAlarmListener{deliver(app,token)}
        listener=callback
        alarm.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP,rest.due,"workout-rest",callback,null)
    }

    fun deliver(c:Context,token:String){
        val p=prefs(c)
        if(p.getString("token",null)!=token)return
        val rest=restore(c) ?: return
        if(SystemClock.elapsedRealtime()<rest.due)return
        p.edit().remove("token").apply()
        if(foreground || !enabled(c))return
        val nm=manager(c)
        nm.createNotificationChannel(NotificationChannel(CHANNEL,"组间休息",NotificationManager.IMPORTANCE_HIGH))
        val open=Intent(c,MainActivity::class.java).setAction(OPEN)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("lift",rest.liftId)
        val notification=Notification.Builder(c,CHANNEL)
            .setSmallIcon(R.drawable.ic_rest)
            .setContentTitle("组间休息结束").setContentText(rest.line)
            .setStyle(Notification.BigTextStyle().bigText(rest.line))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentIntent(PendingIntent.getActivity(c,ID,open,FLAGS))
            .setAutoCancel(true).setTimeoutAfter(600000).build()
        try { nm.notify(ID,notification) } catch (_:SecurityException) { /* Permission revoked. */ }
    }
}

class RestReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        RestAlerts.deliver(context,intent.getStringExtra("token") ?: return)
    }
}
