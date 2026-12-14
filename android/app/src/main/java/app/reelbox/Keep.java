package app.reelbox;
import android.app.*;import android.content.*;import android.os.IBinder;
public class Keep extends Service{
  static int total;
  static Notification note(Context c,String text,int done,int max){c.getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("import","Import",NotificationManager.IMPORTANCE_LOW));
    return new Notification.Builder(c,"import").setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("Reelsbox").setContentText(text).setProgress(max,done,false).setOnlyAlertOnce(true).build();}
  public int onStartCommand(Intent i,int f,int id){startForeground(1,note(this,"Starting import",0,total));return START_NOT_STICKY;}
  public IBinder onBind(Intent i){return null;}
}
