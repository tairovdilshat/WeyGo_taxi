package kg.weygo.service;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import kg.weygo.entity.*;
import kg.weygo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class RideChannel {
    private final RideRequestRepository rides;
    private final RideMessageRepository messages;
    private final Map<Long,Fix> positions=new ConcurrentHashMap<>();
    private record Fix(Long driverId, RouteService.Point point, Instant expires) {}
    public record Message(Long id, Role sender, String body, Instant sentAt) {
        static Message of(RideMessage m) {
            return new Message(m.getId(),m.getSender(),m.getBody(),m.getSentAt());
        }
    }
    public record Snapshot(RouteService.Point point, long validMillis, List<Message> messages) {}

    private RideRequest active(String login,long id,boolean write) {
        return (write ? rides.findLockedById(id) : rides.findById(id))
                .filter(r -> r.getStatus()==RideRequest.Status.ASSIGNED || r.getStatus()==RideRequest.Status.IN_PROGRESS)
                .filter(r -> r.getDriver()!=null && r.getPassenger()!=null)
                .filter(r -> participant(r.getDriver(),login) || participant(r.getPassenger(),login))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
    private boolean participant(User user,String login) {
        return login.equals(user.getLogin()) && !Boolean.TRUE.equals(user.getBlocked());
    }

    @Transactional
    public Message send(String login,long id,String text) {
        var ride=active(login,id,true);
        var sender=participant(ride.getDriver(),login) ? Role.DRIVER : Role.CLIENT;
        return Message.of(messages.save(new RideMessage(ride,sender,text.strip())));
    }

    @Transactional(readOnly=true)
    public Snapshot read(String login,long id) {
        return snapshot(active(login,id,false));
    }

    @Transactional
    public Snapshot publish(String login,long id,RouteService.Point point,long ageMillis) {
        var ride=active(login,id,true);
        if(!participant(ride.getDriver(),login) || !ride.getDriver().canDrive())
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if(point==null || ageMillis>=15000) positions.remove(id);
        else {
            var fix=new Fix(ride.getDriver().getId(),point,Instant.now().plusMillis(15000-ageMillis));
            positions.put(id,fix);
            // A delayed cleanup must never remove a newer sample.
            CompletableFuture.delayedExecutor(15000-ageMillis,TimeUnit.MILLISECONDS)
                    .execute(() -> positions.remove(id,fix));
        }
        return snapshot(ride);
    }

    private Snapshot snapshot(RideRequest ride) {
        var list=messages.findTop50ByRideIdOrderByIdDesc(ride.getId());
        var ordered=new ArrayList<Message>();
        for(int i=list.size()-1;i>=0;i--) ordered.add(Message.of(list.get(i)));
        var fix=positions.get(ride.getId());
        long ttl=fix==null || !fix.driverId().equals(ride.getDriver().getId()) ? 0 :
                Math.max(0,fix.expires().toEpochMilli()-System.currentTimeMillis());
        return new Snapshot(ttl>0 ? fix.point() : null,ttl,ordered);
    }
}
