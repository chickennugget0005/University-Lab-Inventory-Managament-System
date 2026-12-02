package src.model;

import src.storage.*;

public class InventoryManager {
    //attributes
    private Lab lab;
    private ChangeLog changeLog;
    private LabFileManager labFileManager;

    //constructor
    public InventoryManager(Lab lab, ChangeLog changeLog, LabFileManager labFileManager) {
        this.lab = lab;
        this.changeLog = changeLog;
        this.labFileManager = labFileManager;
    }

    //functional methods
    //create a new room within the lab
    public Room createRoom(String name, String memberID) {
        Room newRoom = new Room(lab.generateID(), name, lab);
        
        if(lab.addRoom(newRoom)) { //only return object if the action succeded
            return newRoom;
        }

        return null;
    }

    //create a new collection within a room in the lab (only if said room exists)
    public ContainerCollection createCollection(Room room, String name, String memberID) {
        if(lab.getRooms().contains(room)) {
            ContainerCollection newCollection = new ContainerCollection(lab.generateID(), name, room);
            
            if (room.addCollection(newCollection)) { //only return object if the action succeded
                return newCollection; 
            }
        }

        return null;
    }

    //create a new container wihtin a room in the lab (only if said room exists)
    public Container createContainerInRoom(Room room, String name, String memberID) {
        if(lab.getRooms().contains(room)) {
            Container newContainer = new Container(lab.generateID(), name, room);

            if(room.addContainer(newContainer)) { //only return object if the action succeded
                return newContainer; 
            }
        }

        return null;
    }

    //create a new container witin a collection within a room in the lab (only if said collection exists)
    public Container createContainerInCollection(ContainerCollection containerCol, String name, String memberID) {
        if(lab.getRooms().contains(containerCol.getParentRoom()) && containerCol.getParentRoom().getCollections().contains(containerCol)) {
            Container newContainer = new Container(lab.generateID(), name, containerCol);

            if(containerCol.addContainer(newContainer)) { //only return object if the action succeded
                return newContainer; 
            }
        }

        return null;
    }

    //create a new reusable item within a container (only if said container exists)
    public ReusableItem createReusableItem(Container container, String name, String memberID) {
        Room parentRoom;
        
        //verify that a container was selected
        if(container == null) {
            return null;
        }

        //obtain the ancestor room of the container given
        if(container.getParentCollection() == null) {
            parentRoom = container.getParentRoom();
        } else {
            ContainerCollection parentCollection = container.getParentCollection();
            parentRoom = parentCollection.getParentRoom();
        }

        //determine if the item has a valid filepath to be placed in the lab and if so, add it
        if(lab.getRooms().contains(parentRoom)) {

            //verify that the selected container belongs to the laboratory
            if(container.getParentCollection() == null && !parentRoom.getContainers().contains(container)) {
                return null;
            }

            //verify that a container inside a collection belongs to the laboratory
            if(container.getParentCollection() != null &&
                    (!parentRoom.getCollections().contains(container.getParentCollection()) ||
                    !container.getParentCollection().getContainers().contains(container))) {
                return null;
            }

            ReusableItem item = new ReusableItem(lab.generateID(), name, container);
            
            if(container.addItem(item)) { //only return object if the action succeded
                return item;
            }
        }

        return null;
    }

    //create a new consumable item within a container (only if said container exists)
    public ConsumableItem createConsumableItem(Container container, String name, String memberID) {
        Room parentRoom;

        //verify that a container was selected
        if(container == null) {
            return null;
        }
        
        //obtain the ancestor room of the container given
        if(container.getParentCollection() == null) {
            parentRoom = container.getParentRoom();
        } else {
            ContainerCollection parentCollection = container.getParentCollection();
            parentRoom = parentCollection.getParentRoom();
        }

        //determine if the item has a valid filepath to be placed in the lab and if so, add it
        if(lab.getRooms().contains(parentRoom)) {

            //verify that the selected container belongs to the laboratory
            if(container.getParentCollection() == null && !parentRoom.getContainers().contains(container)) {
                return null;
            }

            //verify that a container inside a collection belongs to the laboratory
            if(container.getParentCollection() != null &&
                    (!parentRoom.getCollections().contains(container.getParentCollection()) ||
                    !container.getParentCollection().getContainers().contains(container))) {
                return null;
            }

            ConsumableItem item = new ConsumableItem(lab.generateID(), name, container);
            
            if(container.addItem(item)) { //only return object if the action succeded
                return item;
            }
        }

        return null;
    }

    //remove an existing room from the lab (only if it is empty)
    public Boolean removeRoom(Room room, String memberID) {
        if(room.isEmpty()) {
            return lab.removeRoom(room);
        }
        
        return false;
    }

    //remove an existing container collection from the lab (only if it is empty)
    public Boolean removeCollection(ContainerCollection containerCol, String memberID) {
        Room parentRoom = containerCol.getParentRoom();
        
        if(lab.getRooms().contains(parentRoom) && containerCol.isEmpty()) {
            return parentRoom.removeCollection(containerCol);
        }

        return false;
    }

    //remove an existing container from the lab (only if it is empty)
    public Boolean removeContainer(Container container, String memberID) {

        //R10.7: The system shall verify that a selected container is empty before allowing its removal.
        //verify that the container belongs to the current laboratory
        if(!isContainerInLab(container)) {
            return false;
        }

        Room parentRoom;
        Boolean inCollection = container.getParentCollection() != null;

        //obtain the ancestor room of the container given
        if(!inCollection) {
            parentRoom = container.getParentRoom();
        } else {
            ContainerCollection parentCollection = container.getParentCollection();
            parentRoom = parentCollection.getParentRoom();
        }

        if(lab.getRooms().contains(parentRoom) && container.isEmpty()) {
            //perform the removal operation from whichever parent the collection has
            if(inCollection) {
                return container.getParentCollection().removeContainer(container);
            } else {
                return parentRoom.removeContainer(container);
            }
        }

        return false;
    }

    //remove an existing item from the lab
    public Boolean removeItem(Item item, String memberID) {
        Room parentRoom;
        Container parentContainer = item.getParentContianer();
        ContainerCollection parentCollection = parentContainer.getParentCollection();
        Boolean inCollection = parentCollection != null;

        //obtain the ancestor room of the parent container of the item given
        if(!inCollection) {
            parentRoom = parentContainer.getParentRoom();
        } else {
            parentRoom = parentCollection.getParentRoom();
        }

        if(lab.getRooms().contains(parentRoom)) { //make sure the operation is occuring within this manager's lab
            if(inCollection && parentCollection.getContainers().contains(parentContainer)) {
                //success case: there is a valid file path through a container collection and the operation is performed
                return parentContainer.removeItem(item);

            } else if (!inCollection && parentRoom.getContainers().contains(parentContainer)) {
                //success case: there is a valid file path directly within a room and the operation is performed
                return parentContainer.removeItem(item);
            }
        }
        
        return false;
    }


    //allow the user to check out reusable items
    //R4.3: The system shall verify that the selected item is classified as reusable before allowing checkout.
    //R4.4: The system shall verify that the selected item is currently available before allowing checkout.
    //R4.5: The system shall record the selected item as checked out when the User confirms a valid checkout.
    public Boolean checkOutItem(ReusableItem item, String memberID) {
        //verify that the item and member ID are valid
        if(item == null || memberID == null || memberID.trim().isEmpty()) {
            return false;
        }

        Container parentContainer = item.getParentContianer();

        //verify that the parent container actually contains the item
        if(parentContainer == null || !parentContainer.getItems().contains(item)) {
            return false;
        }

        ContainerCollection parentCollection = parentContainer.getParentCollection();
        Boolean inCollection = parentCollection != null;
        Room parentRoom;

        //obtain the ancestor room of the selected item
        if(!inCollection) {
            parentRoom = parentContainer.getParentRoom();
        } else {
            parentRoom = parentCollection.getParentRoom();
        }

        //verify that the item exists within this laboratory
        if(lab.getRooms().contains(parentRoom)) {
            if(inCollection && parentCollection.getContainers().contains(parentContainer)) {
                return item.checkOut(memberID);

            } else if(!inCollection && parentRoom.getContainers().contains(parentContainer)) {
                return item.checkOut(memberID);
            }
        }

        return false;
    }

    //allow the user to check in reusable items
    //R4.13: The system shall verify that the selected item is currently checked out before allowing check-in.
    //R4.14: The system shall remove the selected item's checked-out status when the User confirms a valid check-in.
    public Boolean checkInItem(ReusableItem item, String memberID) {
        //verify that the item and member ID are valid
        if(item == null || memberID == null || memberID.trim().isEmpty()) {
            return false;
        }

        Container parentContainer = item.getParentContianer();

        //verify that the parent container actually contains the item
        if(parentContainer == null || !parentContainer.getItems().contains(item)) {
            return false;
        }

        ContainerCollection parentCollection = parentContainer.getParentCollection();
        Boolean inCollection = parentCollection != null;
        Room parentRoom;

        //obtain the ancestor room of the selected item
        if(!inCollection) {
            parentRoom = parentContainer.getParentRoom();
        } else {
            parentRoom = parentCollection.getParentRoom();
        }

        //verify that the item exists within this laboratory
        if(lab.getRooms().contains(parentRoom)) {
            if(inCollection && parentCollection.getContainers().contains(parentContainer)) {
                return item.checkIn();

            } else if(!inCollection && parentRoom.getContainers().contains(parentContainer)) {
                return item.checkIn();
            }
        }

        return false;
    }


    //allow the user to change the quantity of an item
    public Boolean changeQuantity(ConsumableItem item, double amount, String memberID) {
        //validate inputs
        if(item == null || Double.isInfinite(amount)) {
            return false;
        }

        //define variables for identification of "lineage"
        Room parentRoom;
        Container parentContainer = item.getParentContianer();
        ContainerCollection parentCollection = parentContainer.getParentCollection();
        Boolean inCollection = parentCollection != null;

        //check if parent container possesses the item
        if(!parentContainer.getItems().contains(item)) {
            return false;
        }

        //obtain the ancestor room of the parent container of the item given
        if(!inCollection) {
            parentRoom = parentContainer.getParentRoom();
        } else {
            parentRoom = parentCollection.getParentRoom();
        }

        if(lab.getRooms().contains(parentRoom)) { //make sure the operation is occuring within this manager's lab
            if(inCollection && parentCollection.getContainers().contains(parentContainer)) {
                //success case: there is a valid file path through a container collection and the operation is performed
                return item.changeQuantity(amount);

            } else if (!inCollection && parentRoom.getContainers().contains(parentContainer)) {
                //success case: there is a valid file path directly within a room and the operation is performed
                return item.changeQuantity(amount);
            }
        }
        
        return false;
    }


    //R10.4: The system shall validate the required container parent information.
    //verify that a container exists within this laboratory
    public boolean isContainerInLab(Container container) {
        if(container == null) {
            return false;
        }

        ContainerCollection parentCollection = container.getParentCollection();

        //check containers held within a collection
        if(parentCollection != null) {
            Room parentRoom = parentCollection.getParentRoom();

            if(parentRoom != null && lab.getRooms().contains(parentRoom)) {
                if(parentRoom.getCollections().contains(parentCollection)
                        && parentCollection.getContainers().contains(container)) {
                    return true;
                }
            }

            return false;
        }

        //check containers held directly within a room
        Room parentRoom = container.getParentRoom();

        if(parentRoom != null && lab.getRooms().contains(parentRoom)) {
            if(parentRoom.getContainers().contains(container)) {
                return true;
            }
        }

        return false;
    }

    //R10.5: The system shall allow Administrators to modify existing container information.
    //rename a container only if it exists in the laboratory
    public Boolean renameContainer(Container container, String name, String memberID) {
        if(isContainerInLab(container) && name != null && !name.trim().isEmpty()) {
            return container.setName(name.trim());
        }

        return false;
    }

    //getters
    public Lab getLab() {
        return lab;
    }
}
