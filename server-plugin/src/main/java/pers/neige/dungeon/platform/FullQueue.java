package pers.neige.dungeon.platform;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.NonNull;
import org.jetbrains.annotations.Nullable;

/** 仅替换本次新建世界的空队列。Paper 保留任务优先级、取消、状态发布和完成链。 */
abstract class FullQueue {
    private final @NonNull Thread main = Thread.currentThread();
    private @Nullable Field action, task, from, owner, holder;
    private @Nullable Method complete;
    private @Nullable Class<?> full;
    private @Nullable Object level;
    private @Nullable Runnable restore;
    final @NonNull AtomicInteger checkedOffThread = new AtomicInteger();
    int skipped;

    private static @NonNull Field field(@NonNull Class<?> type, @NonNull String name) throws ReflectiveOperationException {
        var field=type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    // 按原始队列的顺序和锁协议，在任务第一次入队、对取出者可见之前只包装执行体。
    @SuppressWarnings("unchecked")
    final void install(@NonNull Object world, @NonNull Object scheduler, @NonNull Class<?> fullType, boolean modern) throws ReflectiveOperationException {
        level=world;
        full=fullType;
        owner=field(full.getSuperclass(),"world");
        holder=field(full,"chunkHolder");
        from=field(full,"fromChunk");
        complete=full.getSuperclass().getDeclaredMethod("complete",from.getType(),Throwable.class);
        complete.setAccessible(true);
        Object executor=field(scheduler.getClass(),"mainThreadExecutor").get(scheduler);
        var type=executor.getClass();
        if(modern) {
            var tasks=field(type,"tasks");
            var old=(ConcurrentSkipListMap<Object,Boolean>)tasks.get(executor);
            if(!old.isEmpty()) throw new IllegalStateException("pending-tasks");
            task=field(Class.forName(type.getName()+"$PrioritisedQueuedTask$Holder"),"task");
            action=field(task.getType(),"execute");
            var replacement=new ConcurrentSkipListMap<Object,Boolean>(old.comparator()) {
                @Override public Boolean put(Object key,Boolean value) {
                    intercept(key);
                    return super.put(key,value);
                }
            };
            tasks.set(executor,replacement);
            restore=()->{
                try {
                    if(tasks.get(executor)!=replacement || !replacement.isEmpty() || !old.isEmpty())
                        throw new IllegalStateException("pending-on-close");
                    tasks.set(executor,old);
                    if(tasks.get(executor)!=old) throw new IllegalStateException("queue-restore");
                } catch(IllegalAccessException e) { throw new IllegalStateException(e); }
            };
        } else {
            var queues=(ArrayDeque<Object>[])field(type,"queues").get(executor);
            action=field(Class.forName(type.getName()+"$PrioritisedTask"),"runnable");
            var old=queues.clone();
            synchronized(queues) {
                for(var queue:queues) if(!queue.isEmpty()) throw new IllegalStateException("pending-tasks");
                for(int i=0;i<queues.length;i++) queues[i]=new ArrayDeque<>() {
                    @Override public boolean add(Object item) {
                        intercept(item);
                        return super.add(item);
                    }
                };
            }
            var installed=queues.clone();
            restore=()->{
                synchronized(queues) {
                    for(int i=0;i<queues.length;i++) {
                        if(queues[i]!=installed[i] || !old[i].isEmpty()) throw new IllegalStateException("queue-changed " + i);
                        if(!queues[i].isEmpty()) throw new IllegalStateException("pending-on-close " + i + " size=" + queues[i].size());
                    }
                    System.arraycopy(old,0,queues,0,queues.length);
                }
            };
        }
    }

    private void intercept(@NonNull Object item) {
        try {
            Object queued = task == null ? item : task.get(item);
            Object job = action.get(queued);
            if (job == null || job.getClass() != full || owner.get(job) != level) return;
            Object proto = from.get(job), target = holder.get(job);
            if (proto == null || !terrainOnly(proto)) return;
            if (Thread.currentThread() != main) checkedOffThread.incrementAndGet();
            action.set(queued, (Runnable) () -> publish((Runnable) job, target, proto));
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // 未修改执行体时，保留原生任务。
        }
    }

    private void publish(@NonNull Runnable job, @NonNull Object target, @NonNull Object proto) {
        if (Thread.currentThread() != main) throw new IllegalStateException("非主线程发布");
        try {
            if (from.get(job) != proto || holder.get(job) != target || !eligible(target, proto)) {
                job.run();
                return;
            }
        } catch (IllegalAccessException ignored) {
            job.run();
            return;
        }
        skipped++;
        Object chunk = null;
        Throwable error = null;
        try {
            chunk = attach(target, proto);
        } catch (Throwable failure) {
            error = failure;
        }
        // 接入发生副作用后严禁重放任务。失败也使用同一条完成链。
        try {
            complete.invoke(job, chunk, error);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("区块完成通知失败", e);
        }
        if (error instanceof ThreadDeath fatal) throw fatal;
    }

    abstract boolean terrainOnly(@NonNull Object proto);
    abstract boolean eligible(@NonNull Object holder, @NonNull Object proto);
    abstract @NonNull Object attach(@NonNull Object holder, @NonNull Object proto) throws ReflectiveOperationException;

    final void restore() {
        if (restore != null) restore.run();
    }
}
