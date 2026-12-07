interface PagerProps {
  pageNo: number;
  totalPages: number;
  totalElements: number;
  onChange: (pageNo: number) => void;
}

export default function Pager({ pageNo, totalPages, totalElements, onChange }: PagerProps) {
  return (
    <div className="d-flex align-items-center justify-content-between">
      <span className="text-muted">{totalElements} found</span>
      <div className="btn-group">
        <button type="button" className="btn btn-outline-secondary btn-sm" disabled={pageNo <= 0}
          onClick={() => onChange(pageNo - 1)}>
          Previous
        </button>
        <span className="btn btn-sm disabled">
          Page {totalPages === 0 ? 0 : pageNo + 1} of {totalPages}
        </span>
        <button type="button" className="btn btn-outline-secondary btn-sm" disabled={pageNo + 1 >= totalPages}
          onClick={() => onChange(pageNo + 1)}>
          Next
        </button>
      </div>
    </div>
  );
}
