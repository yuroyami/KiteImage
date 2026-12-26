import androidx.lifecycle.*;
import java.util.*;

/** Replays the statement order of Coil's ViewTargetRequestDelegate / ViewTargetRequestManager on the real LifecycleRegistry. */
public class Probe3 {
  static final class Owner implements LifecycleOwner {
    final LifecycleRegistry reg = LifecycleRegistry.createUnsafe(this);
    public Lifecycle getLifecycle() { return reg; }
  }
  /** GenericViewTarget: isStarted follows onStart/onStop. Equality by view, as @Poko generates for ImageViewTarget. */
  static final class Target implements DefaultLifecycleObserver {
    final Object view; final String name; boolean isStarted; final List<String> log = new ArrayList<>();
    Target(Object view, String name) { this.view = view; this.name = name; }
    @Override public void onStart(LifecycleOwner o) { isStarted = true; log.add("onStart"); }
    @Override public void onStop(LifecycleOwner o) { isStarted = false; log.add("onStop"); }
    @Override public boolean equals(Object o) { return o instanceof Target && ((Target) o).view == view; }
    @Override public int hashCode() { return System.identityHashCode(view); }
  }
  static final class Manager {                       // ViewTargetRequestManager
    Delegate current;
    void setRequest(Delegate d) { if (current != null) current.dispose(); current = d; }   // :93-96
    void onDetached() { if (current != null) current.dispose(); }                           // :109-111
  }
  static final class Delegate implements DefaultLifecycleObserver {   // ViewTargetRequestDelegate
    final Manager m; final Target t; final Lifecycle l;
    Delegate(Manager m, Target t, Lifecycle l) { this.m = m; this.t = t; this.l = l; }
    void start() {                                   // :62-68
      l.addObserver(this);
      l.removeObserver(t); l.addObserver(t);         // removeAndAddObserver
      m.setRequest(this);
    }
    void dispose() { l.removeObserver(t); l.removeObserver(this); }   // :74-80
  }
  static void report(String title, Owner o, Target t) {
    o.reg.setCurrentState(Lifecycle.State.CREATED);  // the screen goes to the background
    System.out.printf("%-58s events=%s isStarted after onStop=%s observers=%d%n", title, t.log, t.isStarted, o.reg.getObserverCount());
  }
  static Owner resumed() { Owner o = new Owner(); o.reg.setCurrentState(Lifecycle.State.RESUMED); return o; }

  public static void main(String[] a) {
    { Owner o = resumed(); Manager m = new Manager(); Target t = new Target(new Object(), "t");
      new Delegate(m, t, o.reg).start(); report("1 first request, view attached all the time", o, t); }
    { Owner o = resumed(); Manager m = new Manager(); Target t = new Target(new Object(), "t");
      new Delegate(m, t, o.reg).start(); m.onDetached(); new Delegate(m, t, o.reg).start();
      report("2 detach, attach (restart, same target)", o, t); }
    { Owner o = resumed(); Manager m = new Manager(); Target t = new Target(new Object(), "t");
      m.setRequest(new Delegate(m, t, o.reg));       // assertActive() while detached: load() in onCreate / onBindViewHolder
      new Delegate(m, t, o.reg).start(); report("3 load() before attach, then attach (restart)", o, t); }
    { Owner o = resumed(); Manager m = new Manager(); Object view = new Object(); Target t1 = new Target(view, "t1"), t2 = new Target(view, "t2");
      new Delegate(m, t1, o.reg).start(); new Delegate(m, t2, o.reg).start(); report("4 second load() on the same ImageView, equal target", o, t2); }
    { Owner o = resumed(); Manager m = new Manager(); Target t = new Target(new Object(), "t");
      new Delegate(m, t, o.reg).start(); m.onDetached();
      Delegate d = new Delegate(m, t, o.reg); m.setRequest(d); d.l.addObserver(d); d.l.removeObserver(t); d.l.addObserver(t); // dispose the old one first
      report("5 as 2, but old request disposed before the new starts", o, t); }
    { Owner o = resumed(); o.reg.setCurrentState(Lifecycle.State.CREATED); o.reg.setCurrentState(Lifecycle.State.DESTROYED);
      Target t = new Target(new Object(), "t"); o.reg.addObserver(t);
      System.out.printf("%-58s events=%s observers=%d state=%s%n", "6 observer added to a DESTROYED lifecycle", t.log, o.reg.getObserverCount(), o.reg.getCurrentState()); }
  }
}
