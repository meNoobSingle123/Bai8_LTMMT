package bt03_multicast;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.TitledBorder;
import javax.swing.table.DefaultTableModel;

public class SenderFrame extends JFrame {

    public JTextField txtFilePath;
    public JButton btnChooseFile;
    public JLabel lblFileSize, lblTotalBlocks, lblSha256;

    public JTextField txtGroupIp, txtMulticastPort, txtNackPort, txtBlockSize, txtPacketsPerSec, txtRounds, txtTtl;
    public JComboBox<String> cboInterface;
    public JButton btnRefreshNic;
    public JCheckBox chkEnableNack;

    public JButton btnStartMulticast, btnStopMulticast, btnClearLog;

    public JTextField txtTcpTargets;
    public JButton btnRunTcpTest;
    public JTable tblCompare;
    public DefaultTableModel compareModel;

    public JLabel lblCurrentRound, lblSentPackets, lblNackResent, lblElapsedTime;
    public JTextArea txtLog;

    public SenderFrame() {
        setTitle("BT03 - SENDER Nhóm 07 (M071 - Phân phối tệp Multicast)");
        setSize(980, 740);
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        initUI();
    }

    private void initUI() {
        JPanel root = new JPanel(new BorderLayout(8, 8));
        root.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        JPanel topPanel = new JPanel(new GridLayout(1, 2, 10, 0));

        JPanel pnlFile = new JPanel(new GridBagLayout());
        pnlFile.setBorder(new TitledBorder("1. Tệp cần phân phối (tối thiểu 20 MB)"));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;

        txtFilePath = new JTextField();
        txtFilePath.setEditable(false);
        btnChooseFile = new JButton("Chọn tệp...");
        lblFileSize = new JLabel("-");
        lblTotalBlocks = new JLabel("-");
        lblSha256 = new JLabel("-");

        g.gridx = 0; g.gridy = 0; g.weightx = 0; pnlFile.add(new JLabel("Đường dẫn:"), g);
        g.gridx = 1; g.weightx = 1; pnlFile.add(txtFilePath, g);
        g.gridx = 2; g.weightx = 0; pnlFile.add(btnChooseFile, g);

        g.gridx = 0; g.gridy = 1; pnlFile.add(new JLabel("Kích thước:"), g);
        g.gridx = 1; g.gridwidth = 2; pnlFile.add(lblFileSize, g);

        g.gridx = 0; g.gridy = 2; g.gridwidth = 1; pnlFile.add(new JLabel("Tổng số khối:"), g);
        g.gridx = 1; g.gridwidth = 2; pnlFile.add(lblTotalBlocks, g);

        g.gridx = 0; g.gridy = 3; g.gridwidth = 1; pnlFile.add(new JLabel("SHA-256:"), g);
        g.gridx = 1; g.gridwidth = 2; pnlFile.add(lblSha256, g);

        JPanel pnlNet = new JPanel(new GridBagLayout());
        pnlNet.setBorder(new TitledBorder("2. Cấu hình Multicast Nhóm 07 (ID: M071)"));
        GridBagConstraints n = new GridBagConstraints();
        n.insets = new Insets(4, 4, 4, 4);
        n.fill = GridBagConstraints.HORIZONTAL;

        txtGroupIp = new JTextField(PacketCodec.DEFAULT_GROUP_IP);
        txtMulticastPort = new JTextField(String.valueOf(PacketCodec.DEFAULT_MC_PORT));
        txtNackPort = new JTextField(String.valueOf(PacketCodec.DEFAULT_NACK_PORT));
        txtBlockSize = new JTextField(String.valueOf(PacketCodec.MAX_BLOCK_SIZE));
        txtPacketsPerSec = new JTextField("1000");
        txtRounds = new JTextField("3");
        txtTtl = new JTextField(String.valueOf(PacketCodec.DEFAULT_TTL));
        cboInterface = new JComboBox<>();
        btnRefreshNic = new JButton("Quét NIC");
        chkEnableNack = new JCheckBox("Bật gộp & phát bù NACK", true);

        n.gridx = 0; n.gridy = 0; pnlNet.add(new JLabel("Group IP:"), n);
        n.gridx = 1; n.weightx = 1; pnlNet.add(txtGroupIp, n);
        n.gridx = 2; n.weightx = 0; pnlNet.add(new JLabel("Port MC:"), n);
        n.gridx = 3; n.weightx = 0.6; pnlNet.add(txtMulticastPort, n);

        n.gridx = 0; n.gridy = 1; n.weightx = 0; pnlNet.add(new JLabel("Khối (≤1024 B):"), n);
        n.gridx = 1; n.weightx = 1; pnlNet.add(txtBlockSize, n);
        n.gridx = 2; n.weightx = 0; pnlNet.add(new JLabel("Port NACK:"), n);
        n.gridx = 3; n.weightx = 0.6; pnlNet.add(txtNackPort, n);

        n.gridx = 0; n.gridy = 2; n.weightx = 0; pnlNet.add(new JLabel("Tốc độ (gói/s):"), n);
        n.gridx = 1; n.weightx = 1; pnlNet.add(txtPacketsPerSec, n);
        n.gridx = 2; n.weightx = 0; pnlNet.add(new JLabel("Số vòng:"), n);
        n.gridx = 3; n.weightx = 0.6; pnlNet.add(txtRounds, n);

        n.gridx = 0; n.gridy = 3; n.weightx = 0; pnlNet.add(new JLabel("Card mạng:"), n);
        n.gridx = 1; n.gridwidth = 2; n.weightx = 1; pnlNet.add(cboInterface, n);
        n.gridx = 3; n.gridwidth = 1; n.weightx = 0; pnlNet.add(btnRefreshNic, n);

        n.gridx = 0; n.gridy = 4; n.gridwidth = 2; pnlNet.add(chkEnableNack, n);
        n.gridx = 2; n.gridwidth = 1; n.weightx = 0; pnlNet.add(new JLabel("TTL (0/1):"), n);
        n.gridx = 3; n.gridwidth = 1; n.weightx = 0.6; pnlNet.add(txtTtl, n);

        topPanel.add(pnlFile);
        topPanel.add(pnlNet);

        JPanel midPanel = new JPanel(new BorderLayout(8, 8));

        JPanel pnlControls = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        btnStartMulticast = new JButton("Bắt đầu phát Multicast");
        btnStopMulticast = new JButton("Dừng phát");
        btnStopMulticast.setEnabled(false);
        btnClearLog = new JButton("Xóa log");
        pnlControls.add(btnStartMulticast);
        pnlControls.add(btnStopMulticast);
        pnlControls.add(btnClearLog);

        JPanel pnlStats = new JPanel(new GridLayout(1, 4, 10, 0));
        pnlStats.setBorder(new TitledBorder("Trạng thái phát hiện tại"));
        lblCurrentRound = new JLabel("-");
        lblSentPackets = new JLabel("-");
        lblNackResent = new JLabel("-");
        lblElapsedTime = new JLabel("-");
        pnlStats.add(wrapStat("Vòng hiện tại:", lblCurrentRound));
        pnlStats.add(wrapStat("Gói đã phát:", lblSentPackets));
        pnlStats.add(wrapStat("Gói bù NACK:", lblNackResent));
        pnlStats.add(wrapStat("Thời gian (s):", lblElapsedTime));

        midPanel.add(pnlControls, BorderLayout.NORTH);
        midPanel.add(pnlStats, BorderLayout.CENTER);

        JTabbedPane tabs = new JTabbedPane();

        JPanel pnlCompare = new JPanel(new BorderLayout(6, 6));
        pnlCompare.setBorder(BorderFactory.createEmptyBorder(6, 6, 6, 6));
        JPanel pnlTcpBar = new JPanel(new BorderLayout(6, 0));
        txtTcpTargets = new JTextField();
        btnRunTcpTest = new JButton("Chạy đối chứng TCP");
        pnlTcpBar.add(new JLabel("IP:Port máy nhận (vd 192.168.1.10:5072,192.168.1.11:5072): "), BorderLayout.WEST);
        pnlTcpBar.add(txtTcpTargets, BorderLayout.CENTER);
        pnlTcpBar.add(btnRunTcpTest, BorderLayout.EAST);

        compareModel = new DefaultTableModel(
                new String[]{"Số máy nhận", "Chế độ (Multicast / TCP)", "Tốc độ (gói/s)", "Thời gian (s)", "Ghi chú / Mất gói"}, 0
        );
        tblCompare = new JTable(compareModel);
        pnlCompare.add(pnlTcpBar, BorderLayout.NORTH);
        pnlCompare.add(new JScrollPane(tblCompare), BorderLayout.CENTER);

        txtLog = new JTextArea();
        txtLog.setEditable(false);
        txtLog.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 12));
        JScrollPane scrollLog = new JScrollPane(txtLog);

        tabs.addTab("So sánh Multicast vs TCP", pnlCompare);
        tabs.addTab("Nhật ký gửi / NACK", scrollLog);

        JPanel centerWrap = new JPanel(new BorderLayout(8, 8));
        centerWrap.add(midPanel, BorderLayout.NORTH);
        centerWrap.add(tabs, BorderLayout.CENTER);

        root.add(topPanel, BorderLayout.NORTH);
        root.add(centerWrap, BorderLayout.CENTER);
        setContentPane(root);
    }

    private JPanel wrapStat(String title, JLabel val) {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 4, 2));
        p.add(new JLabel(title));
        val.setFont(val.getFont().deriveFont(Font.BOLD));
        p.add(val);
        return p;
    }

    public static void main(String[] args) {
        System.setProperty("java.net.preferIPv4Stack", "true");
        SwingUtilities.invokeLater(() -> {
            SenderFrame frame = new SenderFrame();
            new SenderController(frame);
            frame.setVisible(true);
        });
    }
}
