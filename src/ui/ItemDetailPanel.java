package src.ui;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.ActionListener;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import src.model.ConsumableItem;
import src.model.Item;
import src.model.ReusableItem;

/**
 * Read-only Swing panel that renders common and type-specific item information.
 */
public class ItemDetailPanel extends JPanel {
    private static final long serialVersionUID = 1L;

    /** Displays the selected item's name or the empty-state heading. */
    private final JLabel titleLabel;
    /** Displays the selected item's read-only details. */
    private final JTextArea detailArea;

    private final JButton addQuantityButton;
    private final JButton removeQuantityButton;
    private final JButton checkInButton;
    private final JButton checkOutButton;
    private JPanel actions;

    private Item currenItem;

    /** Creates an initially empty detail view. */
    public ItemDetailPanel() {
        super(new BorderLayout(8, 8));

        setBorder(BorderFactory.createTitledBorder("Item Details"));
        setPreferredSize(new Dimension(280, 260));

        titleLabel = new JLabel("No item selected");
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 16));
        add(titleLabel, BorderLayout.NORTH);

        detailArea = new JTextArea();
        detailArea.setEditable(false);
        detailArea.setLineWrap(true);
        detailArea.setWrapStyleWord(true);
        detailArea.setFont(new Font("SansSerif", Font.PLAIN, 13));
        add(new JScrollPane(detailArea), BorderLayout.CENTER);

        //Separate actions eliminate positive/negative signs for stock changes.
        addQuantityButton = new JButton("Add Quantity");
        removeQuantityButton = new JButton("Remove Quantity");

        //Check-in and check-out remain available for reusable items only.
        checkInButton = new JButton("Check In");
        checkOutButton = new JButton("Check Out");

        actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        actions.add(addQuantityButton);
        actions.add(removeQuantityButton);
        actions.add(checkInButton);
        actions.add(checkOutButton);
        add(actions, BorderLayout.SOUTH);

        clear();
    }

    /**
     * Displays details for the supplied item.
     *
     * @param item item to display; null clears the panel
     */
    public void setItem(Item item) {
        if(item == null) {
            clear();
            return;
        }

        currenItem = item;

        //Only consumables allow quantity adjustment.
        addQuantityButton.setVisible(item instanceof ConsumableItem);
        removeQuantityButton.setVisible(item instanceof ConsumableItem);

        //R4.1: The system shall provide an item checkout interface accessible to authorized Users.
        //R4.11: The system shall provide an item check-in interface accessible to authorized Users.
        checkInButton.setVisible(item instanceof ReusableItem);
        checkOutButton.setVisible(item instanceof ReusableItem);

        //Enable the correct button for the selected reusable item's state.
        if(item instanceof ReusableItem) {
            ReusableItem reusable = (ReusableItem) item;
            if(reusable.isCheckedOut()) {
                checkInButton.setEnabled(true);
                checkOutButton.setEnabled(false);
            } else {
                checkInButton.setEnabled(false);
                checkOutButton.setEnabled(true);
            }
        }

        titleLabel.setText(item.getName());
        StringBuilder details = new StringBuilder();
        details.append("Location: ").append(item.getPath()).append("\n");
        details.append("ID: ").append(item.getItemID()).append("\n");
        details.append("Description: ")
                .append(item.getDescription() == null || item.getDescription().isBlank()
                        ? "No description available" : item.getDescription())
                .append("\n\n");

        if(item instanceof ConsumableItem) {
            ConsumableItem consumable = (ConsumableItem) item;
            details.append("Type: Consumable\n");
            details.append("Quantity: ")
                    .append(java.math.BigDecimal.valueOf(consumable.getQuantity())
                            .stripTrailingZeros().toPlainString())
                    .append(" ").append(consumable.getUnit()).append("\n");

        } else if(item instanceof ReusableItem) {
            ReusableItem reusable = (ReusableItem) item;
            details.append("Type: Reusable\n");
            if(reusable.isCheckedOut()) {
                details.append("Status: Checked Out\n");
                details.append("Holder ID: ").append(reusable.getHolderID()).append("\n");
                details.append("Check-out time: ").append(reusable.getCheckOutTime()).append("\n");
            } else {
                details.append("Status: Available\n");
            }
        } else {
            details.append("Type: Item\n");
        }

        detailArea.setText(details.toString());
        revalidate();
        repaint();
    }

    /** Clears the item details and restores the empty-state message. */
    public void clear() {
        currenItem = null;
        addQuantityButton.setVisible(false);
        removeQuantityButton.setVisible(false);
        checkInButton.setVisible(false);
        checkOutButton.setVisible(false);
        titleLabel.setText("No item selected");
        detailArea.setText("Select an item to view its details.");
        revalidate();
        repaint();
    }

    //getter to obtain selected item
    public Item getItem() {
        return currenItem;
    }

    //Connect the separate add and remove buttons to their controller actions.
    public void addQuantityChangeListeners(ActionListener addListener, ActionListener removeListener) {
        addQuantityButton.addActionListener(addListener);
        removeQuantityButton.addActionListener(removeListener);
    }

    //have an action listener set up for checking in reusable items
    public void addCheckInListener(ActionListener listener) {
        checkInButton.addActionListener(listener);
    }

    //have an action listener set up for checking out reusable items
    public void addCheckOutListener(ActionListener listener) {
        checkOutButton.addActionListener(listener);
    }

    //connect both check-in and checkout buttons to the existing MainScreen logic
    public void addCheckInOutListener(ActionListener listener) {
        checkInButton.addActionListener(listener);
        checkOutButton.addActionListener(listener);
    }
}
