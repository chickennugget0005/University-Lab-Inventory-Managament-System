package src.storage;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import src.model.ConsumableItem;
import src.model.Container;
import src.model.ContainerCollection;
import src.model.Item;
import src.model.Lab;
import src.model.ReusableItem;
import src.model.Room;

/**
 * Reads and writes the minimal lab configuration stored in {@code lab_data.txt}.
 */
public class LabFileManager {
    private static final Path LAB_FILE = Paths.get("lab_data.txt");

    /** Creates the file manager. */
    public LabFileManager() {
    }

    /**
     * Loads the lab name from the current working directory's data file.
     *
     * @return a lab containing the saved name, or {@code null} when no usable record is available
     */
    public static Lab loadLab() {
        // A missing or empty file indicates that no saved lab configuration exists yet.
        if (!Files.exists(LAB_FILE)) {
            return null;
        }

        try {
            List<String> lines = Files.readAllLines(LAB_FILE, StandardCharsets.UTF_8);
            if (lines == null || lines.isEmpty()) { //recieve lines from the save file
                return null;
            }

            //parse header and generate a basic lab
            String header = lines.get(0).trim();
            if (!header.startsWith("LAB|")) { //check for defective header line
                return new Lab(header.isEmpty() ? "Lab" : header);
            }

            String[] labFields = header.split("\\|", -1);
            Lab lab = new Lab(labFields[1], Integer.parseInt(labFields[2])); 

            //restore structure of the lab

            //gather objects by type, beginning with parent classes
            ArrayList<Room> rooms = new ArrayList<>();
            ArrayList<ContainerCollection> collections = new ArrayList<>();
            ArrayList<Container> containers = new ArrayList<>();

            for(int i = 1; i < lines.size(); i++) {
                if(lines.get(i).trim().isEmpty()) { //skip over any blank lines
                    continue;
                }

                String[] fields = lines.get(i).split("\\|", -1);
                int id = Integer.parseInt(fields[1]);

                switch (fields[0]) {
                    case "ROOM": { //ROOM|id|name
                        Room room = new Room(id, fields[2], lab);
                        lab.addRoom(room);
                        rooms.add(room);

                        break;
                    }

                    case "COLLECTION": { //COLLECTION|id|roomID|name
                        Room room = null;
                        for (Room r : rooms) {
                            if (r.getRoomID() == Integer.parseInt(fields[2])) {
                                room = r;
                            }
                        }

                        ContainerCollection collection = new ContainerCollection(id, fields[3], room);
                        room.addCollection(collection);
                        collections.add(collection);

                        break;
                    }

                    case "CONTAINER": { //CONTAINER|id|ROOM or COLLECTION|parentID|name
                        int parentID = Integer.parseInt(fields[3]);
                        Container container;

                        if(fields[2].equals("ROOM")) {
                            Room room = null;
                            for (Room r : rooms) {
                                if (r.getRoomID() == parentID) {
                                    room = r;
                                }
                            }

                            container = new Container(id, fields[4], room);
                            room.addContainer(container);

                        } else if (fields[2].equals("COLLECTION")) {
                            ContainerCollection collection = null;
                            for (ContainerCollection c : collections) {
                                if (c.getCollectionID() == parentID) {
                                    collection = c;
                                }
                            }

                            container = new Container(id, fields[4], collection);
                            collection.addContainer(container);

                        } else {

                            return null;
                        }

                        containers.add(container);

                        break;
                    }

                    case "CONSUMABLE": { //CONSUMABLE|id|containerID|name|description|quantity|unit
                        Container container = null;
                        for (Container c : containers) {
                            if (c.getContainerID() == Integer.parseInt(fields[2])) {
                                container = c;
                            }
                        }
                        
                        ConsumableItem item = new ConsumableItem(id, fields[3], fields[4], container, Double.parseDouble(fields[5]), fields[6]);
                        if(!fields[7].trim().isEmpty()) { //threshold is optional, add if present for that item
                            item.setLowStockThreshold(Double.parseDouble(fields[7]));
                        }

                        container.addItem(item);

                        break;
                    }

                    case "REUSABLE": { //REUSABLE|id|containerID|name|description|holderID|checkOutTime
                        Container container = null;
                        for (Container c : containers) {
                            if (c.getContainerID() == Integer.parseInt(fields[2])) {
                                container = c;
                            }
                        }

                        container.addItem(new ReusableItem(id, fields[3], fields[4], container, fields[5], fields[6]));

                        break;
                    }

                    default: //invalid record type
                        return null;
                }
            }

            return lab; 

        } catch (IOException | RuntimeException e) { //return null file for any fileIO or runtime exceptions during the loading process
            return null;
        }
    }

    /**
     * Saves the lab contents, replacing the prior file contents.
     *
     * @param lab lab to save
     * @return {@code true} if saved; {@code false} for null input or an I/O failure
     */
    public static boolean saveLab(Lab lab) {
        if (lab == null) {
            return false;
        }

        try {
            List<String> lines = new ArrayList<>();
            ArrayList<Container> allContainers = new ArrayList<>(); //collecting all containers for item listing later on 

            // Store the lab information in the header of the save file
            lines.add("LAB|" + lab.getName() + "|" + lab.getNextID());

            for(Room room : lab.getRooms()) {
                //sort the rooms into the top class of the save file
                lines.add("ROOM|" + room.getRoomID() + "|" + room.getName());

                //handle all container collections within a room
                for(ContainerCollection collection : room.getCollections()) {
                    //COLLECTION|id|roomID|name
                    lines.add("COLLECTION|" + collection.getCollectionID() + "|" + room.getRoomID() + "|" + collection.getName());

                    //handle all containers within each container collection
                    for(Container container : collection.getContainers()) {
                        //CONTAINER|id|COLLECTION|collectionID|name
                        lines.add("CONTAINER|" + container.getContainerID() + "|COLLECTION|" + collection.getCollectionID() + "|" + container.getName());
                        allContainers.add(container);
                    }
                }

                //handle the remaining containers that are directly within a room
                for(Container container : room.getContainers()) {
                    //CONTAINER|id|ROOM|roomID|name
                    lines.add("CONTAINER|" + container.getContainerID() + "|ROOM|" + room.getRoomID() + "|" + container.getName());
                    allContainers.add(container);
                }
            }

            //handle all of the items within all of the inventory containers, contained at the end of file
            for(Container container : allContainers) {
                for(Item item : container.getItems()) {
                    //differentiate between consumable and reusable items
                    if(item instanceof ConsumableItem) {
                        ConsumableItem consumable = (ConsumableItem) item;

                        //CONSUMABLE|id|containerID|name|description|quantity|unit|low stock threshold (optional)
                        lines.add("CONSUMABLE|" + consumable.getItemID() + "|" + container.getContainerID() + "|" + consumable.getName() + "|" + consumable.getDescription() + "|" + consumable.getQuantity() + "|" + consumable.getUnit() + "|" + (consumable.hasLowStockThreshold() ? consumable.getLowStockThreshold() : ""));
                    } else {
                        ReusableItem reusable = (ReusableItem) item;

                        //REUSABLE|id|containerID|name|description|holderID|checkOutTime
                        lines.add("REUSABLE|" + reusable.getItemID() + "|" + container.getContainerID() + "|" + reusable.getName() + "|" + reusable.getDescription() + "|" + reusable.getHolderID() + "|" + reusable.getCheckOutTime());
                    }
                }
            }

            Files.write(
                LAB_FILE,
                lines,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE
            );

            return true;
            
        } catch (IOException | RuntimeException e) {
            
            return false;
        }
    }
}
