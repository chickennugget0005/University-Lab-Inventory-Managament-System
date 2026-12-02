package src.model;
import java.time.OffsetDateTime;

public class ReusableItem extends Item {
    //attributes
    private String holderID;
    private String checkOutTime;
    
    //constructors
    //constructor with all attributes for restoring items in inventory from a save file
    public ReusableItem(int itemID, String name, String description, Container parentContainer, String holderID, String checkOutTime) {
        super(itemID, name, description, parentContainer);
        this.holderID = holderID;
        this.checkOutTime = checkOutTime;
    }

    //constructor for creating a new reusable item with default attributes
    public ReusableItem(int itemID, String name, Container parentContainer) {
        super(itemID, name, parentContainer);
        this.holderID = "";
        this.checkOutTime = "";
    }

    //functional methods
    //R4.4: The system shall verify that the selected item is currently available before allowing checkout.
    //R4.5: The system shall record the selected item as checked out when the User confirms a valid checkout.
    //R4.6: The system shall associate the recorded checkout with the Student ID of the User performing the action.
    public boolean checkOut(String memberID) {
        //verify that the item is available and a valid student ID was provided
        if(memberID != null && !memberID.trim().isEmpty() && !isCheckedOut()) {
            holderID = memberID.trim();
            checkOutTime = OffsetDateTime.now().toString();

            return true;
        }

        return false;
    }

    //R4.13: The system shall verify that the selected item is currently checked out before allowing check-in.
    //R4.14: The system shall remove the selected item's checked-out status when the User confirms a valid check-in.
    public boolean checkIn() {
        //only allow an item to be checked in if it is currently checked out
        if(isCheckedOut()) {
            holderID = "";
            checkOutTime = "";

            return true;
        }

        return false;
    }


    //getters
    public boolean isCheckedOut() { //only return not checked out when both holderID and checkOutTime have been cleared
        return !(checkOutTime.isEmpty() && holderID.isEmpty());
    }

    @Override 
    public boolean isReusable() {
        return true;
    }

    public String getHolderID() {
        return holderID;
    }

    public String getCheckOutTime() {
        return checkOutTime;
    }

    //setters
    public boolean setHolderID() {
        //TODO leave for now, I dont know if we want / need setters for these
        return false;
    }

    public boolean setCheckOutTime() {
        //TODO leave for now, I dont know if we want / need setters for these
        return false;
    }
}
